package com.wayfarer.guilds.net;
import com.wayfarer.guilds.core.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

/** One host phone owns the game; every player (including host) uses the same protocol. */
public final class RoomServer implements AutoCloseable {
    private final Game game;
    private final CardCatalog catalog;
    private final ServerSocket socket;
    private final String hostToken=UUID.randomUUID().toString();
    private final Map<Integer,Peer> peers=new LinkedHashMap<>();
    private final Set<Socket> connections=ConcurrentHashMap.newKeySet();
    private final ExecutorService workers=Executors.newFixedThreadPool(8);
    private volatile boolean closed;
    public RoomServer(CardCatalog catalog) throws IOException {
        this.catalog=Objects.requireNonNull(catalog);game=new Game(catalog);
        socket=new ServerSocket();
        socket.setReuseAddress(true);
        try { socket.bind(new InetSocketAddress(Wire.DEFAULT_PORT)); }
        catch(BindException e) { socket.bind(new InetSocketAddress(0)); }
        Thread thread=new Thread(this::accept,"wayfarer-accept"); thread.setDaemon(true); thread.start();
    }
    public int port() { return socket.getLocalPort(); }
    public String hostToken() { return hostToken; }
    private void accept() {
        while(!closed) {
            try {
                Socket s=socket.accept();
                if(connections.size()>=8) { s.close(); continue; }
                connections.add(s); workers.execute(()->serve(s));
            } catch(IOException|RejectedExecutionException e) { if(!closed) close(); break; }
        }
    }
    private static final class Peer {
        final Socket socket; final DataOutputStream out; int id;
        Peer(Socket socket,DataOutputStream out) { this.socket=socket; this.out=out; }
    }
    private void serve(Socket s) {
        Peer peer=null;
        try {
            s.setTcpNoDelay(true); s.setSoTimeout(10000);
            DataInputStream in=new DataInputStream(new BufferedInputStream(s.getInputStream()));
            DataOutputStream out=new DataOutputStream(new BufferedOutputStream(s.getOutputStream()));
            if(!Wire.VERSION.equals(in.readUTF())) { Wire.error(out,"Incompatible game version."); return; }
            if(!catalog.fingerprint().equals(in.readUTF())) { Wire.error(out,"Different card catalog. Install the same build."); return; }
            String name=in.readUTF(), token=in.readUTF();
            boolean host=hostToken.equals(token)&&s.getInetAddress().isLoopbackAddress();
            peer=new Peer(s,out);
            synchronized(this) {
                if(closed) return;
                try { peer.id=game.join(name,host); }
                catch(IllegalArgumentException e) { Wire.error(out,e.getMessage()); return; }
                peers.put(peer.id,peer); broadcast();
            }
            s.setSoTimeout(0);
            while(!closed) {
                String command=in.readUTF(); long revision=in.readLong();
                int index=0; long choiceId=0; List<String> selected=Collections.emptyList();
                if(command.equals("CHOOSE")) {
                    choiceId=in.readLong(); int count=in.readInt();
                    if(count<0||count>Wire.MAX_CHOICES) throw new IOException("Invalid choice selection.");
                    selected=new ArrayList<>(count);
                    for(int i=0;i<count;i++) selected.add(in.readUTF());
                } else index=in.readInt();
                synchronized(this) {
                    try {
                        if(revision!=game.revision()) throw new IllegalArgumentException("The board changed. Try again.");
                        switch(command) {
                            case "START": game.start(peer.id); break;
                            case "PLAY": game.play(peer.id,index); break;
                            case "BUY": game.buy(peer.id,index); break;
                            case "END": game.endTurn(peer.id); break;
                            case "CHOOSE": game.choose(peer.id,choiceId,selected); break;
                            default: throw new IllegalArgumentException("Unrecognized action.");
                        }
                        broadcast();
                    } catch(IllegalArgumentException e) {
                        Wire.error(peer.out,e.getMessage()); Wire.state(peer.out,game.view(peer.id));
                    }
                }
            }
        } catch(IOException|RuntimeException ignored) {
            // Socket closure is handled centrally below.
        } finally {
            connections.remove(s);
            try { s.close(); } catch(IOException ignored) {}
            if(peer!=null && peer.id!=0) synchronized(this) {
                if(peers.remove(peer.id)!=null && !closed) {
                    game.disconnect(peer.id); broadcast();
                }
            }
        }
    }
    private void broadcast() {
        for(Peer p:peers.values()) {
            try { Wire.state(p.out,game.view(p.id)); }
            catch(IOException e) { try { p.socket.close(); } catch(IOException ignored) {} }
        }
    }
    @Override public synchronized void close() {
        if(closed) return; closed=true;
        try { socket.close(); } catch(IOException ignored) {}
        for(Socket s:connections) try { s.close(); } catch(IOException ignored) {}
        connections.clear(); peers.clear(); workers.shutdownNow();
    }
}
