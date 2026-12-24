import com.wayfarer.guilds.core.*;
import com.wayfarer.guilds.net.*;
import java.net.*;
import java.nio.file.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Predicate;

/** Runs without Android or third-party dependencies. */
public class SmokeTest {
    private static CardCatalog catalog;
    private static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);}
    private static final class Probe implements RoomClient.Listener, AutoCloseable {
        final BlockingQueue<Game.View> updates=new LinkedBlockingQueue<>();
        final BlockingQueue<String> errors=new LinkedBlockingQueue<>();
        final RoomClient client;
        Game.View latest;
        Probe(int port,String name,String token){this(port,name,token,catalog);}
        Probe(int port,String name,String token,CardCatalog cards){client=new RoomClient(cards,this);client.connect(InetAddress.getLoopbackAddress(),port,name,token);}
        @Override public void onState(Game.View s){updates.add(s);}
        @Override public void onError(String e){errors.add(e);}
        @Override public void onClosed(String reason){}
        Game.View waitFor(Predicate<Game.View> p)throws Exception{
            long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
            while(System.nanoTime()<until){
                Game.View v=updates.poll(100,TimeUnit.MILLISECONDS);
                if(v!=null){latest=v;if(p.test(v))return v;}
            }
            throw new AssertionError("Timed out waiting for state: "+latest);
        }
        Game.View revision(long revision)throws Exception{return waitFor(v->v.revision()>=revision);}
        String error()throws Exception{String e=errors.poll(5,TimeUnit.SECONDS);check(e!=null,"Expected error");return e;}
        void action(String command,long revision,int index){client.action(command,revision,index);}
        @Override public void close(){client.close();}
    }
    public static void main(String[] args)throws Exception{
        try(InputStream in=Files.newInputStream(Path.of("app/src/main/assets/cards.json"))){catalog=CardCatalog.load(in);}
        // Pure rules validation, deterministic.
        Game game=new Game(catalog,new Random(17));
        int a=game.join("Alice",true), b=game.join("Bob",false);
        try{game.start(b);throw new AssertionError("Non-host started");}catch(IllegalArgumentException expected){}
        game.start(a);
        check(game.view(a).hand().size()==5,"Initial hand");
        check(game.view(b).hand().size()==5,"Initial opponent hand");
        try{game.play(b,0);throw new AssertionError("Off-turn accepted");}catch(IllegalArgumentException expected){}
        game.play(a,0);game.endTurn(a);check(game.view(a).turn()==b,"Turn advances");

        // Real TCP sessions with separate clients and server-side validation.
        try(RoomServer server=new RoomServer(catalog);
            Probe host=new Probe(server.port(),"Host",server.hostToken())){
            Game.View h=host.waitFor(v->v.players().size()==1);
            String changed=Files.readString(Path.of("app/src/main/assets/cards.json")).replace("Provision Pack","Changed Pack");
            try(Probe mismatch=new Probe(server.port(),"Mismatch","",CardCatalog.parse(changed))){check(mismatch.error().contains("Different card catalog"),"Mismatched catalog refused");}
            host.action("START",h.revision(),0);check(host.error().contains("at least"),"Minimum players");
            try(Probe guest=new Probe(server.port(),"Guest","");
                ){
                h=host.waitFor(v->v.players().size()==2);
                Game.View g=guest.waitFor(v->v.players().size()==2);
                check(g.you()!=h.you(),"Distinct identities");
                try(Probe temp=new Probe(server.port(),"Temporary","")){
                    host.waitFor(v->v.players().size()==3);
                    temp.waitFor(v->v.players().size()==3);
                }
                h=host.waitFor(v->v.players().size()==2);
                host.action("START",h.revision(),0);
                h=host.waitFor(v->v.phase()==Game.Phase.PLAYING);
                g=guest.waitFor(v->v.phase()==Game.Phase.PLAYING);
                check(h.hand().size()==5&&g.hand().size()==5,"Personalized snapshots");
                guest.action("PLAY",g.revision(),0);check(guest.error().contains("not your turn"),"Host validates turn");
                long old=h.revision();host.action("PLAY",old,0);h=host.revision(old+1);
                host.action("PLAY",old,0);check(host.error().contains("changed"),"Reject stale actions");
                boolean bought=false;
                int turnCount=0;
                Game.View v=h;
                while(v.phase()==Game.Phase.PLAYING){
                    Probe active=v.turn()==h.you()?host:guest;
                    // Consume current states that were already broadcast.
                    if(active.latest==null||active.latest.revision()<v.revision())active.revision(v.revision());
                    v=active.latest;
                    int actions=0;
                    while(!v.hand().isEmpty()){
                        check(++actions<100,"Finite hand play");
                        active.action("PLAY",v.revision(),0);v=active.revision(v.revision()+1);
                    }
                    for(int i=0;i<v.market().size();i++){
                        if(v.supplies()>=v.market().get(i).cost){
                            active.action("BUY",v.revision(),i);v=active.revision(v.revision()+1);bought=true;break;
                        }
                    }
                    active.action("END",v.revision(),0);v=active.revision(v.revision()+1);
                    check(++turnCount<=Game.MAX_ROUNDS*2,"Finite game");
                }
                check(bought,"Purchase executed");check(v.phase()==Game.Phase.FINISHED,"Game finished");
                check(v.message().contains("renown"),"Final ranking broadcast");
                System.out.println("PASS: two-player TCP game, room join/leave, start permission, turn validation, stale command, purchase, scoring and finish");
            }
        }
        try(RoomServer server=new RoomServer(catalog);Probe host=new Probe(server.port(),"Host",server.hostToken())){
            host.waitFor(v->v.players().size()==1);
            try(Probe p2=new Probe(server.port(),"Two","");Probe p3=new Probe(server.port(),"Three","");Probe p4=new Probe(server.port(),"Four","")){
                Game.View h=host.waitFor(v->v.players().size()==4);
                p2.waitFor(v->v.players().size()==4);p3.waitFor(v->v.players().size()==4);p4.waitFor(v->v.players().size()==4);
                try(Probe full=new Probe(server.port(),"Five","")){check(full.error().contains("full"),"Maximum players");}
                host.action("START",h.revision(),0);host.waitFor(v->v.phase()==Game.Phase.PLAYING);
                p4.waitFor(v->v.phase()==Game.Phase.PLAYING);p4.close();
                check(host.waitFor(v->v.phase()==Game.Phase.ABORTED).message().contains("disconnected"),"Disconnect ends game");
                System.out.println("PASS: four-player TCP room, capacity enforcement, disconnect handling");
            }
        }
    }
}
