package com.wayfarer.guilds.net;
import com.wayfarer.guilds.core.Game;
import com.wayfarer.guilds.core.CardCatalog;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

public final class RoomClient implements AutoCloseable {
    public interface Listener {
        void onState(Game.View state);
        void onError(String error);
        void onClosed(String reason);
    }
    private final Socket socket=new Socket();
    private final Listener listener;
    private final CardCatalog catalog;
    private final ExecutorService writer=Executors.newSingleThreadExecutor();
    private DataOutputStream out;
    private volatile boolean closed;
    public RoomClient(CardCatalog catalog,Listener listener) { this.catalog=catalog;this.listener=listener; }
    public void connect(InetAddress address,int port,String name,String token) {
        Thread thread=new Thread(()->{
            try {
                socket.connect(new InetSocketAddress(address,port),5000); socket.setTcpNoDelay(true);
                DataInputStream in=new DataInputStream(new BufferedInputStream(socket.getInputStream()));
                synchronized(this) {
                    if(closed) return;
                    out=new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
                    out.writeUTF(Wire.VERSION); out.writeUTF(catalog.fingerprint()); out.writeUTF(name); out.writeUTF(token); out.flush();
                }
                socket.setSoTimeout(10000);
                while(!closed) {
                    switch(in.readUTF()) {
                        case "STATE":
                            Game.View v=Wire.readState(in,catalog); socket.setSoTimeout(0); listener.onState(v); break;
                        case "ERROR":
                            String reason=in.readUTF(); listener.onError(reason); break;
                        default: throw new IOException("Invalid server message.");
                    }
                }
            } catch(IOException|RuntimeException e) {
                if(!closed) listener.onClosed(e instanceof EOFException?"Disconnected from host.": "Connection ended: "+(e.getMessage()==null?"network error":e.getMessage()));
            } finally { close(); }
        },"wayfarer-client"); thread.setDaemon(true); thread.start();
    }
    public void action(String command,long revision,int index) {
        if(closed) return;
        try {
            writer.execute(()->{
                try {
                    synchronized(this) {
                        if(closed||out==null) return;
                        out.writeUTF(command); out.writeLong(revision); out.writeInt(index); out.flush();
                    }
                } catch(IOException e) { listener.onClosed("Lost connection while sending action."); close(); }
            });
        } catch(RejectedExecutionException ignored) {}
    }
    public void choice(long revision,long choiceId,List<String> selected) {
        if(closed) return;
        List<String> copy=new ArrayList<>(selected);
        try {
            writer.execute(()->{
                try {
                    synchronized(this) {
                        if(closed||out==null) return;
                        out.writeUTF("CHOOSE"); out.writeLong(revision); out.writeLong(choiceId);
                        out.writeInt(copy.size()); for(String id:copy) out.writeUTF(id); out.flush();
                    }
                } catch(IOException e) { listener.onClosed("Lost connection while sending choice."); close(); }
            });
        } catch(RejectedExecutionException ignored) {}
    }
    @Override public void close() {
        closed=true;
        try { socket.close(); } catch(IOException ignored) {}
        writer.shutdownNow();
    }
}
