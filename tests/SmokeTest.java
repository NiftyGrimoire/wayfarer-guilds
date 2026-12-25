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
    private static int playable(Game.View v){
        for(int i=0;i<v.hand().size();i++)if(Game.canPlay(v.hand().get(i),v.actions()))return i;
        return -1;
    }
    private static int currency(Game.View v){
        for(int i=0;i<v.hand().size();i++)if(v.hand().get(i).types.contains("currency"))return i;
        throw new AssertionError("Expected currency");
    }
    public static void main(String[] args)throws Exception{
        try(InputStream in=Files.newInputStream(Path.of("app/src/main/assets/cards.json"))){catalog=CardCatalog.load(in);}
        String activeCatalog=Files.readString(Path.of("app/src/main/assets/cards.json"));
        check(!activeCatalog.toLowerCase(Locale.ROOT).contains("insight"),"Active catalog has no Insight");
        check(catalog.byId("trail-journal").onPlay.get(0).number("cards",0)==1
            &&catalog.byId("trail-journal").onPlay.get(0).number("actions",0)==1,"Journal draws and refunds an action");
        CardCatalog legacy=CardCatalog.parse(activeCatalog.replaceFirst("\"coins\": 1","\"coins\": 1, \"insight\": 9, \"renown\": 3"));
        PracticeSession legacyPractice=new PracticeSession(legacy,"Legacy resource",new Random(17));
        Game.View lv=legacyPractice.view();
        lv=legacyPractice.action("PLAY",lv.revision(),currency(lv));
        check(lv.players().get(0).renown()==3&&lv.players().get(0).score()==5,"Direct renown counts immediately");
        lv=legacyPractice.action("END",lv.revision(),0);
        check(lv.players().get(0).renown()==3&&lv.players().get(0).score()==5,"No automatic Insight conversion");
        System.out.println("PASS: Insight inactive; direct renown remains immediate");
        // Each current guild action pairs two benefits. Exercise the actual catalog through the engine.
        record GuildBonus(String id,int draws,int coins,int actions,int buys,int renown,boolean trash){}
        List<GuildBonus> expectedBonuses=List.of(
            new GuildBonus("trail-journal",1,0,1,0,0,false),
            new GuildBonus("ridge-scout",1,0,0,1,0,false),
            new GuildBonus("forager",0,2,0,1,0,false),
            new GuildBonus("cartographer",1,1,0,0,0,false),
            new GuildBonus("caravan-trader",1,3,0,0,0,false),
            new GuildBonus("archive-keeper",1,0,0,0,0,true),
            new GuildBonus("frontier-envoy",0,2,1,1,0,false),
            new GuildBonus("mountain-guide",2,1,0,0,0,false),
            new GuildBonus("guild-chronicler",2,0,0,0,1,false));
        check(catalog.cards().stream().filter(c->c.types.contains("action")).count()==expectedBonuses.size(),"Every current action has an effect fixture");
        for(GuildBonus bonus:expectedBonuses){
            RulesEngine rules=new RulesEngine(catalog,new Random(17));
            rules.addPlayer(1);rules.startTurn(new RulesEngine.Turn(1,0,false),2,2);
            RulesEngine.Instance card=rules.seed(1,bonus.id(),RulesEngine.Zone.HAND);
            for(int i=0;i<3;i++)rules.seed(1,"provision-pack",RulesEngine.Zone.DECK);
            rules.play(1,card.id(),1,true);
            check(rules.zone(1,RulesEngine.Zone.HAND).size()==bonus.draws()
                &&rules.resource(1,"coins")==bonus.coins()
                &&rules.resource(1,"actions")==1+bonus.actions()
                &&rules.resource(1,"buys")==2+bonus.buys()
                &&rules.resource(1,"renown")==bonus.renown(),"Guild action effects: "+bonus.id());
            RulesEngine.Choice pending=rules.pendingChoice(1);
            if(bonus.trash()){
                check(pending!=null&&pending.min()==0&&pending.max()==1&&pending.prompt().contains("trash"),"Archive offers optional trash after draw");
                RulesEngine.Instance drawn=rules.zone(1,RulesEngine.Zone.HAND).get(0);
                rules.submit(1,pending.id(),List.of(Long.toString(drawn.id())));
                check(rules.zone(1,RulesEngine.Zone.TRASH).contains(drawn)&&rules.zone(1,RulesEngine.Zone.HAND).isEmpty(),"Archive thins the deck");
            }else check(pending==null,"Simple action resolves immediately");
            int benefits=bonus.trash()?1:0;
            for(int value:new int[]{bonus.draws(),bonus.coins(),bonus.actions(),bonus.buys(),bonus.renown()})
                if(value>0)benefits++;
            check(benefits>=2,"At least two benefits: "+bonus.id());
        }
        check(catalog.cards().stream().filter(c->c.types.contains("action")&&c.isMarket())
            .allMatch(c->c.marketCopies==7),"All guild market piles use the same standard supply");
        check(catalog.cards().stream()
            .filter(c->c.onPlay.stream().anyMatch(e->e.number("renown",0)>0)).count()==1,"Only Chronicler grants direct points");
        RulesEngine optionalTrash=new RulesEngine(catalog,new Random(17));optionalTrash.addPlayer(1);
        RulesEngine.Instance archive=optionalTrash.seed(1,"archive-keeper",RulesEngine.Zone.HAND);
        RulesEngine.Instance keep=optionalTrash.seed(1,"provision-pack",RulesEngine.Zone.DECK);
        optionalTrash.play(1,archive.id(),1,false);
        optionalTrash.submit(1,optionalTrash.pendingChoice(1).id(),List.of());
        check(optionalTrash.zone(1,RulesEngine.Zone.HAND).contains(keep)&&optionalTrash.zone(1,RulesEngine.Zone.TRASH).isEmpty(),"Optional trash may be skipped");
        CardCatalog highRenown=CardCatalog.parse(activeCatalog.replaceFirst("\"coins\": 1","\"coins\": 1, \"renown\": 30"));
        PracticeSession longGame=new PracticeSession(highRenown,"Solo bonus",new Random(17));
        Game.View hv=longGame.view();hv=longGame.action("PLAY",hv.revision(),currency(hv));
        check(hv.players().get(0).score()==32,"Rare renown still scores as a bonus");
        hv=longGame.action("END",hv.revision(),0);
        check(hv.phase()==Game.Phase.PLAYING&&hv.round()==2,"Bonus Renown does not end game early");
        System.out.println("PASS: guild action benefits, optional deck thinning, scarce renown and fixed round limit");
        // Pure rules validation, deterministic.
        Game game=new Game(catalog,new Random(17));
        int a=game.join("Alice",true), b=game.join("Bob",false);
        try{game.start(b);throw new AssertionError("Non-host started");}catch(IllegalArgumentException expected){}
        game.start(a);
        check(game.view(a).hand().size()==5,"Initial hand");
        check(game.view(b).hand().size()==5,"Initial opponent hand");
        try{game.play(b,0);throw new AssertionError("Off-turn accepted");}catch(IllegalArgumentException expected){}
        Game.View initial=game.view(a);
        check(initial.basics().size()==7&&initial.market().size()==Game.MARKET_SIZE,"Separate fixed and rotating supply");
        check(initial.players().get(0).scoreVisible()&&initial.players().get(0).score()==2&&!initial.players().get(1).scoreVisible()&&initial.players().get(1).score()==0,"Own score visible, opponent hidden");
        check(initial.actions()==2&&initial.buys()==2,"Initial turn budget");
        int coin=currency(initial);game.play(a,coin);check(game.view(a).coins()==1&&game.view(a).actions()==2,"Currency play costs no action");
        int original=game.view(a).basics().get(0).copies();game.buyBasic(a,0);
        check(game.view(a).basics().get(0).copies()==original-1&&game.view(a).buys()==1,"Basic pile purchase");
        game.buyBasic(a,0);try{game.buyBasic(a,0);throw new AssertionError("Third purchase accepted");}catch(IllegalArgumentException expected){}
        for(int i=0;i<game.view(a).hand().size();i++)if(game.view(a).hand().get(i).types.contains("score")){
            try{game.play(a,i);throw new AssertionError("Holding played");}catch(IllegalArgumentException expected){}break;
        }
        game.endTurn(a);check(game.view(a).turn()==b,"Turn advances");

        // Supply size depends on player count; the seventh pile is permanent and not in the rotation.
        for(int count=2;count<=4;count++){
            Game scaling=new Game(catalog,new Random(17));
            int first=scaling.join("First",true);
            for(int i=1;i<count;i++)scaling.join("Guest"+i,false);
            scaling.start(first);
            Game.View sv=scaling.view(first);
            check(sv.basics().get(6).card().id.equals("blight")&&sv.basics().get(6).copies()==10*(count-1),"Player-scaled Blight supply");
            check(sv.market().stream().noneMatch(p->p.card().id.equals("blight")),"Blight never rotates into guild market");
            check(sv.hand().stream().noneMatch(c->c.id.equals("blight")),"Blight is not a starter");
        }

        // Single-device practice must go through the same command dispatch as LAN.
        PracticeSession practice=new PracticeSession(catalog,"Solo",new Random(17));
        Game.View solo=practice.view();
        check(solo.phase()==Game.Phase.PLAYING&&solo.round()==1&&solo.players().size()==1&&solo.turn()==solo.you(),"Solo opens immediately on the only player's turn");
        check(solo.hand().size()==5&&solo.players().get(0).score()==2&&solo.players().get(0).scoreVisible(),"Solo starter deck and score");
        check(solo.basics().size()==7&&solo.basics().get(6).copies()==10&&solo.market().size()==5,"Solo has a useful Blight supply and the normal market");
        long oldSolo=solo.revision();
        solo=practice.action("PLAY",oldSolo,currency(solo));
        check(solo.coins()==1&&solo.actions()==2,"Solo uses real currency and action rules");
        try{practice.action("END",oldSolo,0);throw new AssertionError("Stale solo action accepted");}
        catch(IllegalArgumentException expected){check(expected.getMessage().contains("changed"),"Solo stale revision rejected");}
        solo=practice.action("BASIC",solo.revision(),6);
        check(solo.players().get(0).score()==1&&solo.buys()==1&&solo.basics().get(6).copies()==9,"Solo Blight purchase and scoring");
        solo=practice.action("BASIC",solo.revision(),6);
        check(solo.players().get(0).score()==0&&solo.buys()==0,"Solo purchase budget");
        solo=practice.action("END",solo.revision(),0);
        check(solo.round()==2&&solo.turn()==solo.you()&&solo.hand().size()==5&&solo.coins()==0&&solo.actions()==2&&solo.buys()==2,"Solo cleanup, draw and next round");
        solo=practice.action("BASIC",solo.revision(),6);
        check(solo.players().get(0).score()==-1&&solo.players().get(0).scoreVisible(),"Negative solo score visible");
        while(solo.phase()==Game.Phase.PLAYING)solo=practice.action("END",solo.revision(),0);
        check(solo.round()==Game.MAX_ROUNDS&&solo.phase()==Game.Phase.FINISHED&&solo.players().get(0).score()==-1&&solo.message().contains("Final score: -1 points"),"Solo final score rather than multiplayer winner");
        try{practice.action("END",solo.revision(),0);throw new AssertionError("Finished solo turn accepted");}catch(IllegalArgumentException expected){}
        PracticeSession restart=new PracticeSession(catalog,"Solo",new Random(17));
        check(restart.view().round()==1&&restart.view().basics().get(6).copies()==10&&restart.view().players().get(0).score()==2,"New practice resets state");
        System.out.println("PASS: offline solo start, real rules, stale revision, purchases, ten rounds, negative score and fresh session");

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
                long old=h.revision();host.action("PLAY",old,currency(h));h=host.revision(old+1);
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
                    while(v.choice()!=null||playable(v)>=0){
                        check(++actions<100,"Finite hand play");
                        if(v.choice()!=null){
                            check(v.choice().min()==0,"Current catalog offers an optional choice");
                            active.client.choose(v.revision(),v.choice().id(),List.of());
                        }else active.action("PLAY",v.revision(),playable(v));
                        v=active.revision(v.revision()+1);
                    }
                    for(int i=0;i<v.market().size();i++){
                        if(v.coins()>=v.market().get(i).cost()&&v.market().get(i).copies()>0&&v.buys()>0){
                            active.action("BUY",v.revision(),i);v=active.revision(v.revision()+1);bought=true;break;
                        }
                    }
                    if(v.buys()>0&&v.basics().get(0).copies()>0){active.action("BASIC",v.revision(),0);v=active.revision(v.revision()+1);bought=true;}
                    active.action("END",v.revision(),0);v=active.revision(v.revision()+1);
                    check(++turnCount<=Game.MAX_ROUNDS*2,"Finite game");
                }
                check(bought,"Purchase executed");check(v.phase()==Game.Phase.FINISHED,"Game finished");
                check(v.message().contains("points")&&v.players().stream().allMatch(Game.PlayerView::scoreVisible),"Final ranking broadcast");
                System.out.println("PASS: two-player TCP game, room join/leave, start permission, turn validation, stale command, purchase, scoring and finish");
            }
        }
        // Exhaust the Blight pile and finish a real network match with a negative score.
        try(RoomServer server=new RoomServer(catalog);Probe host=new Probe(server.port(),"Blighted",server.hostToken())){
            host.waitFor(v->v.players().size()==1);
            try(Probe guest=new Probe(server.port(),"Unblighted","")){
                Game.View h=host.waitFor(v->v.players().size()==2);
                guest.waitFor(v->v.players().size()==2);
                host.action("START",h.revision(),0);h=host.waitFor(v->v.phase()==Game.Phase.PLAYING);
                Game.View g=guest.waitFor(v->v.phase()==Game.Phase.PLAYING);
                for(int round=1;round<=Game.MAX_ROUNDS;round++){
                    if(round<=5){
                        for(int purchaseIndex=0;purchaseIndex<2;purchaseIndex++){
                            long previous=h.revision();
                            host.action("BASIC",previous,6);h=host.revision(previous+1);
                            int bought=(round-1)*2+purchaseIndex+1;
                            check(h.basics().get(6).copies()==10-bought&&h.coins()==0,"Blight purchase consumes stock, not coins");
                            check(h.players().get(0).scoreVisible()&&h.players().get(0).score()==2-bought,"Visible own signed score");
                            g=guest.revision(h.revision());
                            check(!g.players().get(0).scoreVisible()&&g.players().get(0).score()==0,"Opponent signed score remains private");
                        }
                    }else if(round==6){
                        host.action("BASIC",h.revision(),6);check(host.error().contains("empty"),"Empty Blight pile rejected");
                    }
                    if(h.hand().stream().anyMatch(c->c.id.equals("blight"))){
                        int index=0;while(!h.hand().get(index).id.equals("blight"))index++;
                        host.action("PLAY",h.revision(),index);check(host.error().contains("cannot be played"),"Blight cannot be played");
                    }
                    long endRevision=h.revision()+1;host.action("END",h.revision(),0);g=guest.waitFor(v->v.turn()==v.you()&&v.revision()>=endRevision);
                    guest.action("END",g.revision(),0);h=host.revision(g.revision()+1);
                }
                check(h.phase()==Game.Phase.FINISHED&&h.players().get(0).scoreVisible()&&h.players().get(0).score()==-8,"Negative final score survives wire protocol");
                check(h.players().get(1).scoreVisible()&&h.players().get(1).score()==2&&h.message().startsWith("Unblighted wins"),"Winner ranked correctly with negative opponent");
                System.out.println("PASS: Blight over TCP, signed scores, privacy, empty pile, unplayable card and final ranking");
            }
        }
        // A high-income fixture isolates scoring and explicit legal purchase validation.
        String source=Files.readString(Path.of("app/src/main/assets/cards.json"));
        CardCatalog rich=CardCatalog.parse(source.replace("\"coins\": 1","\"coins\": 8"));
        PracticeSession richPractice=new PracticeSession(rich,"Solo trader",new Random(17));
        Game.View rv=richPractice.view();rv=richPractice.action("PLAY",rv.revision(),currency(rv));
        Game.Pile offer=rv.market().get(0);int previousCoins=rv.coins();
        rv=richPractice.action("BUY",rv.revision(),0);
        check(rv.coins()==previousCoins-offer.cost()&&rv.buys()==1&&rv.players().get(0).discard()==1,"Solo purchases from rotating market");
        check(rv.market().stream().noneMatch(p->p.card().id.equals(offer.card().id)),"Solo bought offer rotates");

        Game scoreGame=new Game(rich,new Random(17));
        int sa=scoreGame.join("A",true),sb=scoreGame.join("B",false);scoreGame.start(sa);
        scoreGame.play(sa,currency(scoreGame.view(sa)));
        scoreGame.buyBasic(sa,5);
        check(scoreGame.view(sa).players().get(0).score()==8,"Six-point holding increases total score immediately");
        check(!scoreGame.view(sb).players().get(0).scoreVisible()&&scoreGame.view(sb).players().get(0).score()==0,"Purchased holding does not expose private score");

        // Advanced inspection fixture through both solo and actual network command paths.
        String choiceSource=source.replaceFirst("\"coins\": 1\\s*}", "\"coins\": 1}, {\"effect\":\"inspectAndReorder\",\"look\":2,\"maxDiscard\":1}");
        CardCatalog choiceCatalog=CardCatalog.parse(choiceSource);
        PracticeSession choicePractice=new PracticeSession(choiceCatalog,"Solo",new Random(17));
        Game.View cv=choicePractice.view();
        cv=choicePractice.action("PLAY",cv.revision(),currency(cv));
        check(cv.choice()!=null&&cv.revealed().size()==2,"Solo inspection reveals private cards");
        try{choicePractice.action("END",cv.revision(),0);throw new AssertionError("Solo skipped pending choice");}catch(IllegalArgumentException expected){}
        cv=choicePractice.choose(cv.revision(),cv.choice().id(),List.of());
        check(cv.choice()!=null&&cv.choice().ordered(),"Solo choice continues to reorder");
        List<String> ordered=cv.choice().options().stream().map(RulesEngine.Option::id).toList();
        cv=choicePractice.choose(cv.revision(),cv.choice().id(),ordered);
        check(cv.choice()==null&&cv.choosing()==0,"Solo choice resolution resumed");
        cv=choicePractice.action("END",cv.revision(),0);
        check(cv.round()==2&&cv.turn()==cv.you(),"Solo continues after effect choice");
        System.out.println("PASS: offline private inspection and ordered choices");

        try(RoomServer server=new RoomServer(choiceCatalog);Probe host=new Probe(server.port(),"Host",server.hostToken(),choiceCatalog)){
            host.waitFor(v->v.players().size()==1);
            try(Probe guest=new Probe(server.port(),"Guest","",choiceCatalog)){
                Game.View h=host.waitFor(v->v.players().size()==2);guest.waitFor(v->v.players().size()==2);
                host.action("START",h.revision(),0);h=host.waitFor(v->v.phase()==Game.Phase.PLAYING);
                guest.waitFor(v->v.phase()==Game.Phase.PLAYING);
                host.action("PLAY",h.revision(),currency(h));
                h=host.waitFor(v->v.choice()!=null);Game.View g=guest.revision(h.revision());
                check(h.revealed().size()==2&&g.revealed().isEmpty()&&g.choice()==null&&g.choosing()==h.you(),"Private inspection and choice routing");
                guest.client.choose(g.revision(),h.choice().id(),List.of());check(guest.error().contains("matching choice"),"Wrong choice owner rejected");
                host.action("END",h.revision(),0);check(host.error().contains("pending choice"),"Turn locked while choice pending");
                host.client.choose(h.revision(),h.choice().id(),List.of());
                h=host.waitFor(v->v.choice()!=null&&v.choice().ordered());
                List<String> order=h.choice().options().stream().map(RulesEngine.Option::id).toList();
                host.client.choose(h.revision(),h.choice().id(),order);
                h=host.waitFor(v->v.choosing()==0);check(h.choice()==null,"Choice continuation completed across TCP");
                System.out.println("PASS: basic score and private inspection, ordered choice, owner validation and resumed play");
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
