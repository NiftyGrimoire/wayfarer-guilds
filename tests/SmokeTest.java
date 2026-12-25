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
    private static int firstTreasure(List<Card> hand){
        for(int i=0;i<hand.size();i++)if(hand.get(i).types.contains("treasure"))return i;
        return -1;
    }
    private static int pileIndex(Game.View v,String id){
        for(int i=0;i<v.market().size();i++)if(v.market().get(i).card().id.equals(id)&&v.market().get(i).remaining()>0)return i;
        return -1;
    }
    private static int buyChoice(Game.View v){
        if(v.coins()>=8){int i=pileIndex(v,"province");if(i>=0)return i;}
        if(v.coins()>=6){int i=pileIndex(v,"gold");if(i>=0)return i;}
        if(v.coins()>=3){int i=pileIndex(v,"silver");if(i>=0)return i;}
        return -1;
    }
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
    private static final String CHOICE_CATALOG = """
            {
              "schemaVersion": 1,
              "catalogId": "choice-test",
              "cards": [
                {"id":"copper","name":"Copper","cost":0,"types":["treasure"],"marketCopies":60,"description":"Copper.","play":[{"effect":"bonus","coins":1}]},
                {"id":"silver","name":"Silver","cost":3,"types":["treasure"],"marketCopies":40,"description":"Silver.","play":[{"effect":"bonus","coins":2}]},
                {"id":"gold","name":"Gold","cost":6,"types":["treasure"],"marketCopies":30,"description":"Gold.","play":[{"effect":"bonus","coins":3}]},
                {"id":"estate","name":"Estate","cost":2,"types":["victory"],"marketCopies":12,"description":"Estate.","play":[]},
                {"id":"duchy","name":"Duchy","cost":5,"types":["victory"],"marketCopies":12,"description":"Duchy.","play":[]},
                {"id":"province","name":"Province","cost":8,"types":["victory"],"marketCopies":12,"description":"Province.","play":[]},
                {"id":"curse","name":"Curse","cost":0,"types":["curse"],"marketCopies":30,"description":"Curse.","play":[]},
                {"id":"cellar","name":"Cellar","cost":2,"types":["action"],"starterCopies":20,"marketCopies":10,"description":"Test Cellar.","play":[{"effect":"bonus","actions":1},{"effect":"cellar"}]},
                {"id":"test-action-1","name":"Test Action 1","cost":3,"types":["action"],"marketCopies":10,"description":"Test action.","play":[{"effect":"bonus","cards":1}]},
                {"id":"test-action-2","name":"Test Action 2","cost":3,"types":["action"],"marketCopies":10,"description":"Test action.","play":[{"effect":"bonus","cards":1}]},
                {"id":"test-action-3","name":"Test Action 3","cost":3,"types":["action"],"marketCopies":10,"description":"Test action.","play":[{"effect":"bonus","cards":1}]},
                {"id":"test-action-4","name":"Test Action 4","cost":3,"types":["action"],"marketCopies":10,"description":"Test action.","play":[{"effect":"bonus","cards":1}]},
                {"id":"test-action-5","name":"Test Action 5","cost":3,"types":["action"],"marketCopies":10,"description":"Test action.","play":[{"effect":"bonus","cards":1}]},
                {"id":"test-action-6","name":"Test Action 6","cost":3,"types":["action"],"marketCopies":10,"description":"Test action.","play":[{"effect":"bonus","cards":1}]},
                {"id":"test-action-7","name":"Test Action 7","cost":3,"types":["action"],"marketCopies":10,"description":"Test action.","play":[{"effect":"bonus","cards":1}]},
                {"id":"test-action-8","name":"Test Action 8","cost":3,"types":["action"],"marketCopies":10,"description":"Test action.","play":[{"effect":"bonus","cards":1}]},
                {"id":"test-action-9","name":"Test Action 9","cost":3,"types":["action"],"marketCopies":10,"description":"Test action.","play":[{"effect":"bonus","cards":1}]}
              ]
            }
            """;
    public static void main(String[] args)throws Exception{
        try(InputStream in=Files.newInputStream(Path.of("app/src/main/assets/cards.json"))){catalog=CardCatalog.load(in);}
        // Pure rules validation, deterministic.
        Game game=new Game(catalog,new Random(17));
        int a=game.join("Alice",true), b=game.join("Bob",false);
        try{game.start(b);throw new AssertionError("Non-host started");}catch(IllegalArgumentException expected){}
        game.start(a);
        Game.View start=game.view(a);
        check(start.hand().size()==5,"Initial hand");
        check(game.view(b).hand().size()==5,"Initial opponent hand");
        check(start.market().size()==17,"Seven base and ten kingdom supply piles");
        check(start.turnPhase()==Game.TurnPhase.ACTION&&!start.bought()&&!start.busy()
                &&start.actions()==1&&start.buys()==1&&start.coins()==0,"Initial Dominion turn state");
        try{game.play(b,0);throw new AssertionError("Off-turn accepted");}catch(IllegalArgumentException expected){}
        int playable=firstTreasure(start.hand());
        check(playable>=0,"Starting hand has a Treasure");
        game.play(a,playable);
        Game.View after=game.view(a);
        check(after.turnPhase()==Game.TurnPhase.BUY&&!after.bought(),"First Treasure enters Buy phase");
        check(after.coins()>=1,"Treasure produced coins");
        int curse=pileIndex(after,"curse");
        check(curse>=0,"Curse pile available");
        game.buy(a,curse);
        after=game.view(a);
        check(after.bought()&&after.buys()==0&&after.turnPhase()==Game.TurnPhase.BUY,"Purchase recorded");
        int second=firstTreasure(after.hand());
        check(second>=0,"Starting hand has a second Treasure");
        try{game.play(a,second);throw new AssertionError("Treasure after buy accepted");}catch(IllegalArgumentException expected){}
        game.endTurn(a);
        Game.View bStart=game.view(b);
        check(bStart.turn()==b&&bStart.turnPhase()==Game.TurnPhase.ACTION&&!bStart.bought()&&!bStart.busy(),"Turn advance resets phase");
        game.buy(b,pileIndex(bStart,"curse"));
        Game.View bAfter=game.view(b);
        check(bAfter.bought()&&bAfter.turnPhase()==Game.TurnPhase.BUY,"Buying ends the Action phase");

        // Real TCP sessions with separate clients and server-side validation.
        try(RoomServer server=new RoomServer(catalog);
            Probe host=new Probe(server.port(),"Host",server.hostToken())){
            Game.View h=host.waitFor(v->v.players().size()==1);
            String changed=Files.readString(Path.of("app/src/main/assets/cards.json")).replace("Copper","Changed Copper");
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
                long old=h.revision();host.action("PLAY",old,firstTreasure(h.hand()));h=host.revision(old+1);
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
                    while(true){
                        int treasure=firstTreasure(v.hand());
                        if(treasure<0)break;
                        check(++actions<100,"Finite hand play");
                        active.action("PLAY",v.revision(),treasure);v=active.revision(v.revision()+1);
                    }
                    while(v.buys()>0){
                        int pile=buyChoice(v);
                        if(pile<0)break;
                        active.action("BUY",v.revision(),pile);v=active.revision(v.revision()+1);bought=true;
                    }
                    active.action("END",v.revision(),0);v=active.revision(v.revision()+1);
                    check(++turnCount<=200,"Finite game");
                }
                check(bought,"Purchase executed");check(v.phase()==Game.Phase.FINISHED,"Game finished");
                check(v.message().contains("victory points"),"Final ranking broadcast");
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
        choiceRoomTest();
    }
    private static void choiceRoomTest()throws Exception{
        CardCatalog testCatalog=CardCatalog.parse(CHOICE_CATALOG);
        try(RoomServer server=new RoomServer(testCatalog);
            Probe host=new Probe(server.port(),"Host",server.hostToken(),testCatalog)){
            host.waitFor(v->v.players().size()==1);
            try(Probe guest=new Probe(server.port(),"Guest","",testCatalog)){
                Game.View h=host.waitFor(v->v.players().size()==2);
                Game.View g=guest.waitFor(v->v.players().size()==2);
                host.action("START",h.revision(),0);
                h=host.waitFor(v->v.phase()==Game.Phase.PLAYING);
                g=guest.waitFor(v->v.phase()==Game.Phase.PLAYING);
                check(h.turn()==h.you()&&h.hand().size()==5&&h.hand().stream().allMatch(c->c.id.equals("cellar")),"Deterministic starter hand");
                check(h.actions()==1&&!h.busy()&&!g.busy()&&h.turnPhase()==Game.TurnPhase.ACTION,"Initial state over TCP");
                host.action("PLAY",h.revision(),0);
                long playRev=h.revision()+1;
                h=host.waitFor(v->v.revision()>=playRev);
                g=guest.waitFor(v->v.revision()>=playRev);
                check(h.busy()&&h.choice()!=null&&h.choice().options().size()==4,"Private choice delivered to actor");
                check(g.busy()&&g.choice()==null,"Busy flag visible and opponent choice hidden");
                long choiceRev=h.revision(), afterRev=choiceRev+1;
                String picked=h.choice().options().get(0).id();
                host.client.choice(h.revision(),h.choice().id(),List.of(picked));
                h=host.waitFor(v->v.revision()>=afterRev);
                g=guest.waitFor(v->v.revision()>=afterRev);
                check(h.choice()==null&&!h.busy()&&h.hand().size()==4&&h.actions()==1,"Cellar resolved through CHOOSE");
                int hostId=h.you(); Game.View resolved=h;
                check(resolved.players().stream().anyMatch(p->p.id()==hostId&&p.deck()==14&&p.discard()==1),"Cellar discarded one and drew one");
                check(!g.busy()&&g.choice()==null,"Opponent state cleared after choice");
                host.action("END",h.revision(),0);
                long endRev=h.revision()+1;
                g=guest.waitFor(v->v.revision()>=endRev);
                check(g.turn()==g.you()&&!g.busy()&&g.turnPhase()==Game.TurnPhase.ACTION&&!g.bought()&&g.hand().size()==5,
                        "Turn passes over TCP after choice");
                System.out.println("PASS: TCP choice command, private choice snapshot, busy state and next turn");
            }
        }
    }
}
