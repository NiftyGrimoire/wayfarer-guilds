import com.wayfarer.guilds.core.*;
import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;

/** Focused interaction checks for Intrigue and Seaside second-edition cards. */
public final class ExpansionTest {
    private static CardCatalog catalog;
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}

    private static RulesEngine fresh(){return fresh(1);}
    private static RulesEngine fresh(int initialActions){
        RulesEngine e=new RulesEngine(catalog,new Random(73));
        e.addPlayer(1);e.addPlayer(2);
        for(Card c:catalog.cards())e.setSupply(c.id,Math.max(10,c.marketCopies));
        e.startTurn(e.nextTurn(5),initialActions,1);
        return e;
    }
    private static RulesEngine.Instance seed(RulesEngine e,int player,String id,RulesEngine.Zone zone){
        return e.seed(player,id,zone);
    }
    private static RulesEngine.Instance seed(RulesEngine e,String id,RulesEngine.Zone zone){
        return seed(e,1,id,zone);
    }
    private static void play(RulesEngine e,int player,RulesEngine.Instance card,boolean action){
        e.play(player,card.id(),1,action);
    }
    private static void play(RulesEngine e,RulesEngine.Instance card,boolean action){
        play(e,1,card,action);
    }
    private static RulesEngine.Choice choice(RulesEngine e,int player){
        RulesEngine.Choice c=e.pendingChoice(player);check(c!=null,"Expected a choice for player "+player);return c;
    }
    private static List<String> optionIds(RulesEngine.Choice c){
        List<String> ids=new ArrayList<>();for(RulesEngine.Option o:c.options())ids.add(o.id());return ids;
    }
    private static void choose(RulesEngine e,int player,String... ids){
        RulesEngine.Choice c=choice(e,player);e.submit(player,c.id(),Arrays.asList(ids));
    }
    private static void choose(RulesEngine e,String... ids){choose(e,1,ids);}
    private static String optionForLabel(RulesEngine.Choice c,String label){
        for(RulesEngine.Option o:c.options())if(o.label().equals(label))return o.id();
        throw new AssertionError("Missing option labeled "+label);
    }
    private static boolean owns(RulesEngine e,int player,RulesEngine.Zone zone,String id){
        for(RulesEngine.Instance card:e.zone(player,zone))if(card.card().id.equals(id))return true;
        return false;
    }
    private static boolean owns(RulesEngine e,RulesEngine.Zone zone,String id){return owns(e,1,zone,id);}
    private static long count(RulesEngine e,int player,RulesEngine.Zone zone,String id){
        return e.zone(player,zone).stream().filter(c->c.card().id.equals(id)).count();
    }
    private static void gain(RulesEngine e,int player,String id,String destination){
        Map<String,Object> p=new LinkedHashMap<>();p.put("id",id);p.put("destination",destination);
        e.resolve(player,Collections.singletonList(new EffectSpec("gain",p)));
    }
    private static RulesEngine gameEngine(Game game)throws Exception{
        Field field=Game.class.getDeclaredField("engine");field.setAccessible(true);return (RulesEngine)field.get(game);
    }

    public static void main(String[] args)throws Exception{
        try(InputStream in=Files.newInputStream(Path.of("app/src/main/assets/cards.json"))){
            catalog=CardCatalog.load(in);
        }
        String[] required={"baron","courtier","lurker","replace","pawn","patrol","astrolabe",
                "blockade","haven","island","outpost","pirate","sailor","sea-chart","tactician","wharf"};
        for(String id:required)check(catalog.byId(id)!=null,"Missing expansion card "+id);

        bridgeAndPawn();
        caravansHavensIslandsAndTacticians();
        treasureMapAndScores();
        treasuryEndTurnChoiceDoesNotStall();
        swindlerReplacementGoesToVictim();
        tradingPostRequiresTwoCards();
        stewardTrashesCards();
        lurkerOnlyTouchesActions();
        sailorPlaysGainedDurationOnce();
        sailorNextTurnTrashIsOptional();
        corsairAttackAndOncePerTurn();
        blockadeSetsAsideCursesAndReturns();
        monkeyStopsAtOwnersNextTurn();
        durationOrderChoiceAndMandatoryDiscard();
        diplomatReactionDiscardsThree();
        upgradeHandlesEmptyHand();
        smugglersDeduplicatesLastTurnGains();
        outpostExtraTurnRules();
        repeatedActionPlaysAreCounted();
        secretPassagePlacesCardAnywhere();
        replaceAttackRespectsMoat();
        pirateReactionPlaysFromHand();
        localHotseatGameFlow();

        System.out.println("PASS: Intrigue and Seaside second-edition cards");
    }

    private static void bridgeAndPawn(){
        RulesEngine bridge=fresh();
        RulesEngine.Instance bridgeCard=seed(bridge,"bridge",RulesEngine.Zone.HAND);
        play(bridge,bridgeCard,true);
        check(bridge.resource(1,"buys")==2&&bridge.resource(1,"coins")==1
                &&bridge.cost(1,catalog.byId("silver"))==2,"Bridge gives resources and reduces costs");
        bridge.endTurn(1);

        RulesEngine pawn=fresh();
        RulesEngine.Instance pawnCard=seed(pawn,"pawn",RulesEngine.Zone.HAND);
        seed(pawn,"copper",RulesEngine.Zone.DECK);
        play(pawn,pawnCard,true);
        choose(pawn,"card","coin");
        check(pawn.zone(1,RulesEngine.Zone.HAND).size()==1&&pawn.resource(1,"coins")==1,
                "Pawn applies two different benefits");
    }

    private static void caravansHavensIslandsAndTacticians(){
        RulesEngine caravan=fresh();
        RulesEngine.Instance caravanCard=seed(caravan,"caravan",RulesEngine.Zone.HAND);
        for(int i=0;i<7;i++)seed(caravan,"copper",RulesEngine.Zone.DECK);
        play(caravan,caravanCard,true);
        check(caravan.zone(1,RulesEngine.Zone.HAND).size()==1,"Caravan draws now");
        caravan.endTurn(1);
        caravan.startTurn(caravan.nextTurn(5),1,1);caravan.endTurn(2);
        caravan.startTurn(caravan.nextTurn(5),1,1);
        check(caravan.zone(1,RulesEngine.Zone.HAND).size()>=6,"Caravan draws on the next turn");

        RulesEngine haven=fresh();
        RulesEngine.Instance havenCard=seed(haven,"haven",RulesEngine.Zone.HAND);
        RulesEngine.Instance hidden=seed(haven,"silver",RulesEngine.Zone.HAND);
        play(haven,havenCard,true);
        choose(haven,String.valueOf(hidden.id()));
        check(haven.zone(1,RulesEngine.Zone.SET_ASIDE).contains(hidden),"Haven sets aside a card");
        haven.endTurn(1);haven.startTurn(haven.nextTurn(5),1,1);haven.endTurn(2);
        haven.startTurn(haven.nextTurn(5),1,1);
        check(haven.zone(1,RulesEngine.Zone.HAND).contains(hidden),"Haven returns its card");

        RulesEngine island=fresh();
        RulesEngine.Instance islandCard=seed(island,"island",RulesEngine.Zone.HAND);
        RulesEngine.Instance islandCargo=seed(island,"copper",RulesEngine.Zone.HAND);
        play(island,islandCard,true);choose(island,String.valueOf(islandCargo.id()));
        check(island.zone(1,RulesEngine.Zone.ISLAND_MAT).contains(islandCard)
                &&island.zone(1,RulesEngine.Zone.ISLAND_MAT).contains(islandCargo)
                &&island.score(1)==2,"Island stores cards and scores");

        RulesEngine tactician=fresh();
        RulesEngine.Instance tacticianCard=seed(tactician,"tactician",RulesEngine.Zone.HAND);
        seed(tactician,"copper",RulesEngine.Zone.HAND);
        play(tactician,tacticianCard,true);
        choose(tactician,String.valueOf(tactician.zone(1,RulesEngine.Zone.HAND).get(0).id()));
        check(tactician.zone(1,RulesEngine.Zone.HAND).isEmpty(),"Tactician discards the hand");
        tactician.endTurn(1);tactician.startTurn(tactician.nextTurn(5),1,1);tactician.endTurn(2);
        tactician.startTurn(tactician.nextTurn(5),1,1);
        check(tactician.resource(1,"actions")==2&&tactician.resource(1,"buys")==2,
                "Tactician grants next-turn actions and buys");
    }

    private static void treasureMapAndScores(){
        RulesEngine map=fresh();
        RulesEngine.Instance mapCard=seed(map,"treasure-map",RulesEngine.Zone.HAND);
        seed(map,"treasure-map",RulesEngine.Zone.HAND);
        play(map,mapCard,true);
        check(map.zone(1,RulesEngine.Zone.TRASH).size()==2&&map.zone(1,RulesEngine.Zone.DECK).size()==4,
                "Treasure Map trashes two maps and gains four Golds");
    }

    private static void treasuryEndTurnChoiceDoesNotStall()throws Exception{
        CardCatalog gameCatalog=CardCatalog.parse(treasuryCatalog());
        Game game=new Game(gameCatalog,new Random(2));
        game.join("A",true);game.join("B",false);game.start(1);
        RulesEngine engine=gameEngine(game);
        int actor=engine.active();
        engine.seed(actor,"treasury",RulesEngine.Zone.PLAY);
        game.endTurn(actor);
        check(game.view(actor).busy(),"Treasury leaves the end-of-turn choice pending");
        Game.ChoiceView pending=game.view(actor).choice();
        check(pending!=null,"Treasury presents a turn-end choice");
        game.choose(actor,pending.id(),Collections.singletonList("yes"));
        int next=engine.active();
        check(next!=0&&next!=actor,"Treasury choice resumes the next turn");
        check(game.view(next).turn()==next&&game.phase()==Game.Phase.PLAYING,
                "Game is playable after resolving the turn-end choice");
        game.endTurn(next);
        check(game.phase()==Game.Phase.PLAYING&&engine.active()!=0,"Turn flow continues normally after Treasury");
    }

    private static String treasuryCatalog(){
        StringBuilder s=new StringBuilder("{\"schemaVersion\":1,\"catalogId\":\"treasury-test\",\"cards\":[");
        s.append("{\"id\":\"copper\",\"name\":\"Copper\",\"cost\":0,\"types\":[\"treasure\"],\"starterCopies\":7,\"marketCopies\":60,\"description\":\"C\",\"play\":[{\"effect\":\"bonus\",\"coins\":1}]},");
        s.append("{\"id\":\"silver\",\"name\":\"Silver\",\"cost\":3,\"types\":[\"treasure\"],\"marketCopies\":40,\"description\":\"S\",\"play\":[{\"effect\":\"bonus\",\"coins\":2}]},");
        s.append("{\"id\":\"gold\",\"name\":\"Gold\",\"cost\":6,\"types\":[\"treasure\"],\"marketCopies\":30,\"description\":\"G\",\"play\":[{\"effect\":\"bonus\",\"coins\":3}]},");
        s.append("{\"id\":\"estate\",\"name\":\"Estate\",\"cost\":2,\"types\":[\"victory\"],\"starterCopies\":3,\"marketCopies\":12,\"description\":\"E\",\"play\":[]},");
        s.append("{\"id\":\"duchy\",\"name\":\"Duchy\",\"cost\":5,\"types\":[\"victory\"],\"marketCopies\":12,\"description\":\"D\",\"play\":[]},");
        s.append("{\"id\":\"province\",\"name\":\"Province\",\"cost\":8,\"types\":[\"victory\"],\"marketCopies\":12,\"description\":\"P\",\"play\":[]},");
        s.append("{\"id\":\"curse\",\"name\":\"Curse\",\"cost\":0,\"types\":[\"curse\"],\"marketCopies\":10,\"description\":\"C\",\"play\":[]},");
        for(int i=1;i<10;i++)s.append("{\"id\":\"dummy-").append(i).append("\",\"name\":\"Dummy ").append(i)
                .append("\",\"cost\":2,\"types\":[\"action\"],\"marketCopies\":10,\"description\":\"D\",\"play\":[]},");
        s.append("{\"id\":\"treasury\",\"name\":\"Treasury\",\"cost\":5,\"types\":[\"action\"],\"marketCopies\":10,\"description\":\"T\",")
                .append("\"play\":[{\"effect\":\"bonus\",\"cards\":1,\"actions\":1,\"coins\":1}],")
                .append("\"triggers\":[{\"event\":\"turnEnd\",\"timing\":\"before\",\"zone\":\"play\",\"scope\":\"any\",\"optional\":false,\"effects\":[{\"effect\":\"treasuryEnd\"}]}]}");
        return s.append("]}").toString();
    }

    private static void swindlerReplacementGoesToVictim(){
        RulesEngine e=fresh();
        RulesEngine.Instance sw=seed(e,"swindler",RulesEngine.Zone.HAND);
        seed(e,2,"silver",RulesEngine.Zone.DECK);
        play(e,sw,true);
        RulesEngine.Choice c=choice(e,1);
        check(optionIds(c).contains("silver"),"Swindler offers a same-cost replacement");
        choose(e,"silver");
        check(owns(e,2,RulesEngine.Zone.TRASH,"silver"),"Swindler trashes the victim's top card");
        check(owns(e,2,RulesEngine.Zone.DISCARD,"silver"),"Swindler gives the replacement to the victim");
        check(!owns(e,1,RulesEngine.Zone.DISCARD,"silver")&&!owns(e,1,RulesEngine.Zone.HAND,"silver"),
                "Swindler does not give the replacement to the attacker");
    }

    private static void tradingPostRequiresTwoCards(){
        RulesEngine zero=fresh();
        RulesEngine.Instance tp0=seed(zero,"trading-post",RulesEngine.Zone.HAND);
        play(zero,tp0,true);
        check(!owns(zero,RulesEngine.Zone.HAND,"silver")&&!owns(zero,RulesEngine.Zone.DISCARD,"silver")
                &&!owns(zero,RulesEngine.Zone.TRASH,"silver"),"Trading Post with no cards gains nothing");

        RulesEngine one=fresh();
        RulesEngine.Instance tp1=seed(one,"trading-post",RulesEngine.Zone.HAND);
        RulesEngine.Instance only=seed(one,"copper",RulesEngine.Zone.HAND);
        play(one,tp1,true);
        choose(one,String.valueOf(only.id()));
        check(one.zone(1,RulesEngine.Zone.TRASH).contains(only),"Trading Post trashes the only card");
        check(!owns(one,RulesEngine.Zone.HAND,"silver")&&!owns(one,RulesEngine.Zone.DISCARD,"silver"),
                "Trading Post does not gain Silver after trashing fewer than two cards");

        RulesEngine two=fresh();
        RulesEngine.Instance tp2=seed(two,"trading-post",RulesEngine.Zone.HAND);
        RulesEngine.Instance a=seed(two,"copper",RulesEngine.Zone.HAND);
        RulesEngine.Instance b=seed(two,"estate",RulesEngine.Zone.HAND);
        play(two,tp2,true);
        choose(two,String.valueOf(a.id()),String.valueOf(b.id()));
        check(two.zone(1,RulesEngine.Zone.TRASH).contains(a)&&two.zone(1,RulesEngine.Zone.TRASH).contains(b),
                "Trading Post trashes two cards");
        check(owns(two,RulesEngine.Zone.HAND,"silver"),"Trading Post gains Silver to hand after trashing two cards");
    }

    private static void stewardTrashesCards(){
        RulesEngine e=fresh();
        RulesEngine.Instance st=seed(e,"steward",RulesEngine.Zone.HAND);
        RulesEngine.Instance c1=seed(e,"copper",RulesEngine.Zone.HAND);
        RulesEngine.Instance c2=seed(e,"copper",RulesEngine.Zone.HAND);
        play(e,st,true);
        choose(e,"trash");
        choose(e,String.valueOf(c1.id()),String.valueOf(c2.id()));
        check(e.zone(1,RulesEngine.Zone.TRASH).contains(c1)&&e.zone(1,RulesEngine.Zone.TRASH).contains(c2),
                "Steward trashes the selected cards");
        check(!owns(e,RulesEngine.Zone.DISCARD,"copper"),"Steward does not discard the cards instead");
    }

    private static void lurkerOnlyTouchesActions(){
        RulesEngine e=fresh(2);
        RulesEngine.Instance st=seed(e,"steward",RulesEngine.Zone.HAND);
        RulesEngine.Instance action=seed(e,"village",RulesEngine.Zone.HAND);
        RulesEngine.Instance nonAction=seed(e,"estate",RulesEngine.Zone.HAND);
        RulesEngine.Instance lurker=seed(e,"lurker",RulesEngine.Zone.HAND);
        play(e,st,true);
        choose(e,"trash");
        choose(e,String.valueOf(action.id()),String.valueOf(nonAction.id()));
        play(e,lurker,true);
        choose(e,"gain");
        RulesEngine.Choice trashChoice=choice(e,1);
        List<String> ids=optionIds(trashChoice);
        check(ids.contains(String.valueOf(action.id()))&&!ids.contains(String.valueOf(nonAction.id())),
                "Lurker only offers Action cards from the trash");
        choose(e,String.valueOf(action.id()));
        check(owns(e,RulesEngine.Zone.DISCARD,"village"),"Lurker gains the Action card from the trash");

        RulesEngine supply=fresh();
        RulesEngine.Instance l=seed(supply,"lurker",RulesEngine.Zone.HAND);
        int before=supply.pile("village");
        play(supply,l,true);
        choose(supply,"trash");
        choose(supply,"village");
        check(supply.pile("village")==before-1,"Lurker trashes an Action card from the Supply");
    }

    private static void sailorPlaysGainedDurationOnce(){
        RulesEngine e=fresh();
        RulesEngine.Instance sailor=seed(e,"sailor",RulesEngine.Zone.HAND);
        seed(e,"copper",RulesEngine.Zone.DECK);
        play(e,sailor,true);
        gain(e,1,"caravan","discard");
        RulesEngine.Choice c=choice(e,1);
        check(c.prompt().contains("Caravan"),"Sailor reacts to the gained Duration card");
        choose(e,"yes");
        check(owns(e,RulesEngine.Zone.PLAY,"caravan"),"Sailor plays the gained Duration card");
        check(count(e,1,RulesEngine.Zone.PLAY,"sailor")==1,"Sailor does not replay itself");
        check(owns(e,RulesEngine.Zone.HAND,"copper")&&e.resource(1,"actions")==2,
                "The Duration card played by Sailor resolves its effects");

        gain(e,1,"haven","discard");
        check(e.pendingChoice(1)==null,"Sailor's gained-Duration play is once per turn");
        check(owns(e,1,RulesEngine.Zone.DISCARD,"haven"),"Second gained Duration remains unplayed");
    }

    private static void sailorNextTurnTrashIsOptional(){
        RulesEngine e=fresh();
        RulesEngine.Instance sailor=seed(e,"sailor",RulesEngine.Zone.HAND);
        for(int i=0;i<7;i++)seed(e,"copper",RulesEngine.Zone.DECK);
        play(e,sailor,true);
        e.endTurn(1);
        e.startTurn(e.nextTurn(5),1,1);
        e.endTurn(2);
        e.startTurn(e.nextTurn(5),1,1);
        check(e.resource(1,"coins")==2,"Sailor gives +2 coins next turn");
        RulesEngine.Choice ch=choice(e,1);
        check(ch.min()==0&&ch.max()==1,"Sailor's next-turn trash is optional");
        RulesEngine.Instance chosen=e.zone(1,RulesEngine.Zone.HAND).get(0);
        choose(e,String.valueOf(chosen.id()));
        check(e.zone(1,RulesEngine.Zone.TRASH).contains(chosen),"Sailor trashes the chosen card next turn");
    }

    private static void corsairAttackAndOncePerTurn(){
        RulesEngine e=fresh(2);
        RulesEngine.Instance c1=seed(e,"corsair",RulesEngine.Zone.HAND);
        RulesEngine.Instance c2=seed(e,"corsair",RulesEngine.Zone.HAND);
        RulesEngine.Instance s1=seed(e,2,"silver",RulesEngine.Zone.HAND);
        RulesEngine.Instance s2=seed(e,2,"silver",RulesEngine.Zone.HAND);
        play(e,c1,true);play(e,c2,true);
        check(e.resource(1,"coins")==4,"Corsair gives +2 coins per play");
        e.endTurn(1);
        e.startTurn(e.nextTurn(5),1,1);
        play(e,2,s1,false);
        check(e.zone(2,RulesEngine.Zone.TRASH).contains(s1),"Corsair trashes the first Silver played");
        check(e.resource(2,"coins")==2,"The trashed Silver still gave coins");
        play(e,2,s2,false);
        check(e.zone(2,RulesEngine.Zone.PLAY).contains(s2)&&!e.zone(2,RulesEngine.Zone.TRASH).contains(s2),
                "Multiple Corsairs only trash one Silver per turn");
        check(e.resource(2,"coins")==4,"The second Silver still gave coins");

        RulesEngine moat=fresh();
        RulesEngine.Instance corsair=seed(moat,"corsair",RulesEngine.Zone.HAND);
        RulesEngine.Instance m=seed(moat,2,"moat",RulesEngine.Zone.HAND);
        RulesEngine.Instance silver=seed(moat,2,"silver",RulesEngine.Zone.HAND);
        play(moat,corsair,true);
        RulesEngine.Choice reply=choice(moat,2);
        check(offerContains(reply,"yes"),"Corsair opens an attack reaction window");
        moat.submit(2,reply.id(),Collections.singletonList("yes"));
        moat.endTurn(1);
        moat.startTurn(moat.nextTurn(5),1,1);
        play(moat,2,silver,false);
        check(moat.zone(2,RulesEngine.Zone.PLAY).contains(silver)&&!moat.zone(2,RulesEngine.Zone.TRASH).contains(silver),
                "Moat prevents Corsair's Silver trash");
        check(moat.zone(2,RulesEngine.Zone.HAND).contains(m),"Moat stays in hand");
    }

    private static boolean offerContains(RulesEngine.Choice c,String id){
        for(RulesEngine.Option o:c.options())if(o.id().equals(id))return true;return false;
    }

    private static void blockadeSetsAsideCursesAndReturns(){
        RulesEngine e=fresh();
        RulesEngine.Instance blockade=seed(e,"blockade",RulesEngine.Zone.HAND);
        play(e,blockade,true);
        RulesEngine.Choice pick=choice(e,1);
        check(optionIds(pick).contains("silver")&&!optionIds(pick).contains("province"),
                "Blockade only offers cards costing up to 4");
        choose(e,"silver");
        RulesEngine.Instance setAside=e.zone(1,RulesEngine.Zone.SET_ASIDE).get(0);
        check(setAside.card().id.equals("silver"),"Blockade sets the gained card aside");
        check(e.zone(1,RulesEngine.Zone.PLAY).contains(blockade),"Blockade stays in play");
        e.endTurn(1);
        e.startTurn(e.nextTurn(5),1,1);
        int cursesBefore=e.pile("curse");
        gain(e,2,"silver","discard");
        check(owns(e,2,RulesEngine.Zone.DISCARD,"curse"),"Other player gains a Curse for a blocked card");
        check(e.pile("curse")==cursesBefore-1,"Blockade curse comes from the Curse pile");
        long curses=count(e,2,RulesEngine.Zone.DISCARD,"curse");
        gain(e,2,"copper","discard");
        check(count(e,2,RulesEngine.Zone.DISCARD,"curse")==curses,"Blockade triggers only on a matching card");
        e.endTurn(2);
        e.startTurn(e.nextTurn(5),1,1);
        check(e.zone(1,RulesEngine.Zone.HAND).contains(setAside),"Blockade returns the set-aside card next turn");

        RulesEngine moat=fresh();
        RulesEngine.Instance b=seed(moat,"blockade",RulesEngine.Zone.HAND);
        seed(moat,2,"moat",RulesEngine.Zone.HAND);
        play(moat,b,true);
        choose(moat,"silver");
        RulesEngine.Choice reply=choice(moat,2);
        check(offerContains(reply,"yes")&&offerContains(reply,"no"),"Blockade opens an attack reaction window");
        moat.submit(2,reply.id(),Collections.singletonList("yes"));
        moat.endTurn(1);
        moat.startTurn(moat.nextTurn(5),1,1);
        gain(moat,2,"silver","discard");
        check(!owns(moat,2,RulesEngine.Zone.DISCARD,"curse"),"Moat prevents Blockade's Curse");
    }

    private static void monkeyStopsAtOwnersNextTurn(){
        RulesEngine e=fresh();
        RulesEngine.Instance monkey=seed(e,"monkey",RulesEngine.Zone.HAND);
        for(int i=0;i<8;i++)seed(e,"copper",RulesEngine.Zone.DECK);
        play(e,monkey,true);
        e.endTurn(1);
        e.startTurn(e.nextTurn(5),1,1);
        gain(e,2,"copper","discard");
        check(e.zone(1,RulesEngine.Zone.HAND).size()==1,"Monkey draws when the right player gains before the next turn");
        e.endTurn(2);
        e.startTurn(e.nextTurn(5),1,1);
        check(e.zone(1,RulesEngine.Zone.HAND).size()==6,"Monkey draws at the start of the owner's next turn");
        long hand=e.zone(1,RulesEngine.Zone.HAND).size();
        gain(e,2,"copper","discard");
        check(e.zone(1,RulesEngine.Zone.HAND).size()==hand,"Old Monkey trigger is inactive during the owner's next turn");
    }

    private static void durationOrderChoiceAndMandatoryDiscard(){
        RulesEngine e=fresh(2);
        RulesEngine.Instance tide=seed(e,"tide-pools",RulesEngine.Zone.HAND);
        RulesEngine.Instance wharf=seed(e,"wharf",RulesEngine.Zone.HAND);
        for(int i=0;i<15;i++)seed(e,"copper",RulesEngine.Zone.DECK);
        play(e,tide,true);play(e,wharf,true);
        e.endTurn(1);
        e.startTurn(e.nextTurn(5),1,1);
        e.endTurn(2);
        e.startTurn(e.nextTurn(5),1,1);
        RulesEngine.Choice order=choice(e,1);
        check(order.options().size()==2,"Multiple start-of-turn Duration effects ask for an order");
        String wharfOption=optionForLabel(order,"Wharf");
        e.submit(1,order.id(),Collections.singletonList(wharfOption));
        check(e.zone(1,RulesEngine.Zone.HAND).size()==7,"Wharf resolves first and draws two cards");
        RulesEngine.Choice discard=choice(e,1);
        check(discard.min()==2&&discard.max()==2,"Tide Pools discard is mandatory");
        List<String> handIds=new ArrayList<>();
        for(RulesEngine.Instance card:e.zone(1,RulesEngine.Zone.HAND))handIds.add(String.valueOf(card.id()));
        e.submit(1,discard.id(),handIds.subList(0,2));
        check(e.zone(1,RulesEngine.Zone.HAND).size()==5,"Tide Pools discards two cards after drawing");
        check(e.resource(1,"buys")==2,"Wharf's next-turn buy was applied");

        RulesEngine sw=fresh();
        RulesEngine.Instance witch=seed(sw,"sea-witch",RulesEngine.Zone.HAND);
        for(int i=0;i<12;i++)seed(sw,"copper",RulesEngine.Zone.DECK);
        play(sw,witch,true);
        sw.endTurn(1);
        sw.startTurn(sw.nextTurn(5),1,1);sw.endTurn(2);
        sw.startTurn(sw.nextTurn(5),1,1);
        RulesEngine.Choice seaDiscard=choice(sw,1);
        check(seaDiscard.min()==2&&seaDiscard.max()==2,"Sea Witch next-turn discard is mandatory");
        List<String> ids=new ArrayList<>();
        for(RulesEngine.Option o:seaDiscard.options())if(ids.size()<2)ids.add(o.id());
        sw.submit(1,seaDiscard.id(),ids);
        check(sw.zone(1,RulesEngine.Zone.HAND).size()==5,"Sea Witch draws two and discards two next turn");
    }

    private static void diplomatReactionDiscardsThree(){
        RulesEngine e=fresh();
        seed(e,"witch",RulesEngine.Zone.HAND);
        RulesEngine.Instance witch=e.zone(1,RulesEngine.Zone.HAND).get(0);
        seed(e,2,"diplomat",RulesEngine.Zone.HAND);
        for(int i=0;i<4;i++)seed(e,2,"copper",RulesEngine.Zone.HAND);
        for(int i=0;i<2;i++)seed(e,2,"copper",RulesEngine.Zone.DECK);
        play(e,witch,true);
        RulesEngine.Choice react=choice(e,2);
        check(offerContains(react,"yes")&&offerContains(react,"no"),"Diplomat offers a reaction choice");
        e.submit(2,react.id(),Collections.singletonList("yes"));
        RulesEngine.Choice discard=choice(e,2);
        check(discard.min()==3&&discard.max()==3,"Diplomat reaction discard is mandatory");
        List<String> ids=new ArrayList<>();
        for(RulesEngine.Option o:discard.options())if(ids.size()<3)ids.add(o.id());
        e.submit(2,discard.id(),ids);
        check(owns(e,2,RulesEngine.Zone.DISCARD,"curse"),"Witch attack continues after Diplomat reaction");
    }

    private static void upgradeHandlesEmptyHand(){
        RulesEngine e=fresh();
        RulesEngine.Instance upgrade=seed(e,"upgrade",RulesEngine.Zone.HAND);
        play(e,upgrade,true);
        check(e.pendingChoice(1)==null&&e.zone(1,RulesEngine.Zone.HAND).isEmpty(),
                "Upgrade does nothing when there is no card in hand to trash");
    }

    private static void smugglersDeduplicatesLastTurnGains(){
        RulesEngine e=fresh();
        e.endTurn(1);
        e.startTurn(e.nextTurn(5),1,1);
        gain(e,2,"silver","discard");gain(e,2,"silver","discard");gain(e,2,"copper","discard");
        e.endTurn(2);
        e.startTurn(e.nextTurn(5),1,1);
        RulesEngine.Instance smugglers=seed(e,"smugglers",RulesEngine.Zone.HAND);
        play(e,smugglers,true);
        RulesEngine.Choice c=choice(e,1);
        List<String> ids=optionIds(c);
        check(ids.stream().filter("silver"::equals).count()==1,"Smugglers offers one option per card name");
        check(ids.contains("copper"),"Smugglers includes other cards gained last turn");
        choose(e,"silver");
        check(owns(e,RulesEngine.Zone.DISCARD,"silver"),"Smugglers gains the chosen card");
    }

    private static void outpostExtraTurnRules(){
        RulesEngine e=fresh(3);
        RulesEngine.Instance village=seed(e,"village",RulesEngine.Zone.HAND);
        RulesEngine.Instance first=seed(e,"outpost",RulesEngine.Zone.HAND);
        play(e,village,true);play(e,first,true);
        e.endTurn(1);
        RulesEngine.Turn extra=e.nextTurn(5);
        check(extra.player()==1&&extra.extra()&&extra.handSize()==3,
                "Outpost works after another Action and grants a 3-card extra turn");
        e.startTurn(extra,1,1);
        RulesEngine.Instance second=seed(e,"outpost",RulesEngine.Zone.HAND);
        play(e,second,true);
        e.endTurn(1);
        RulesEngine.Turn next=e.nextTurn(5);
        check(next.player()==2&&!next.extra(),"Outpost does not grant an extra turn after its own extra turn");
    }

    private static void repeatedActionPlaysAreCounted(){
        RulesEngine e=fresh();
        RulesEngine.Instance throne=seed(e,"throne-room",RulesEngine.Zone.HAND);
        RulesEngine.Instance conspirator=seed(e,"conspirator",RulesEngine.Zone.HAND);
        seed(e,"copper",RulesEngine.Zone.DECK);
        play(e,throne,true);
        RulesEngine.Choice c=choice(e,1);
        check(optionIds(c).contains(String.valueOf(conspirator.id())),"Throne Room offers an Action to replay");
        choose(e,String.valueOf(conspirator.id()));
        check(e.playedActions(1)==3,"Throne Room and its repeated Action count as three Actions played");
        check(e.resource(1,"coins")==4,"Conspirator triggers on both plays");
        check(e.zone(1,RulesEngine.Zone.HAND).size()==1&&owns(e,RulesEngine.Zone.HAND,"copper"),
                "The third Action play draws the Conspirator card");
    }

    private static void secretPassagePlacesCardAnywhere(){
        RulesEngine e=fresh();
        RulesEngine.Instance passage=seed(e,"secret-passage",RulesEngine.Zone.HAND);
        seed(e,1,"copper",RulesEngine.Zone.DECK);
        seed(e,1,"silver",RulesEngine.Zone.DECK);
        RulesEngine.Instance gold=seed(e,1,"gold",RulesEngine.Zone.DECK);
        RulesEngine.Instance top=seed(e,1,"copper",RulesEngine.Zone.DECK);
        play(e,passage,true);
        check(e.zone(1,RulesEngine.Zone.HAND).contains(top)&&e.zone(1,RulesEngine.Zone.HAND).contains(gold),
                "Secret Passage draws two cards");
        choose(e,String.valueOf(top.id()));
        RulesEngine.Choice position=choice(e,1);
        check(position.options().size()==3,"Secret Passage offers every position in a three-card deck");
        choose(e,"1");
        List<RulesEngine.Instance> deck=e.zone(1,RulesEngine.Zone.DECK);
        check(deck.size()==3&&deck.get(1).id()==top.id(),"Secret Passage inserts the card at the chosen deck position");
        check(!e.zone(1,RulesEngine.Zone.HAND).contains(top),"Secret Passage removes the card from hand");
    }

    private static void replaceAttackRespectsMoat(){
        RulesEngine e=fresh();
        RulesEngine.Instance replaceCard=seed(e,"replace",RulesEngine.Zone.HAND);
        RulesEngine.Instance estate=seed(e,"estate",RulesEngine.Zone.HAND);
        seed(e,2,"moat",RulesEngine.Zone.HAND);
        play(e,replaceCard,true);
        RulesEngine.Choice reply=choice(e,2);
        check(offerContains(reply,"yes")&&offerContains(reply,"no"),
                "Replace opens its attack reaction before card choices");
        e.submit(2,reply.id(),Collections.singletonList("yes"));
        RulesEngine.Choice trash=choice(e,1);
        e.submit(1,trash.id(),Collections.singletonList(String.valueOf(estate.id())));
        RulesEngine.Choice gain=choice(e,1);
        check(optionIds(gain).contains("mill"),"Replace offers a card costing up to 2 more");
        e.submit(1,gain.id(),Collections.singletonList("mill"));
        check(!owns(e,2,RulesEngine.Zone.DISCARD,"curse"),"Moat prevents Replace's Curse");
        check(owns(e,RulesEngine.Zone.DECK,"mill"),"Replace puts an Action card onto the deck");

        RulesEngine hit=fresh();
        RulesEngine.Instance replace2=seed(hit,"replace",RulesEngine.Zone.HAND);
        RulesEngine.Instance estate2=seed(hit,"estate",RulesEngine.Zone.HAND);
        play(hit,replace2,true);
        RulesEngine.Choice trash2=choice(hit,1);
        hit.submit(1,trash2.id(),Collections.singletonList(String.valueOf(estate2.id())));
        RulesEngine.Choice gain2=choice(hit,1);
        hit.submit(1,gain2.id(),Collections.singletonList("mill"));
        check(owns(hit,2,RulesEngine.Zone.DISCARD,"curse"),
                "Replace gives other players a Curse for a Victory card");
    }

    private static void localHotseatGameFlow(){
        Game game=new Game(catalog,new Random(7));
        int first=game.join("Alice",true), second=game.join("Bob",false);
        game.start(first);
        check(game.phase()==Game.Phase.PLAYING&&game.view(first).turn()==first,
                "Local hotseat game starts with the first player");
        check(game.view(first).you()==first&&game.view(second).you()==second,
                "Each local player receives a personalized view");
        check(game.view(first).hand().size()==5&&game.view(second).hand().size()==5,
                "Local hotseat starting hands are dealt");
        game.endTurn(first);
        check(game.phase()==Game.Phase.PLAYING&&game.view(second).turn()==second,
                "Local hotseat game advances to the second player");
        game.endTurn(second);
        check(game.phase()==Game.Phase.PLAYING&&game.view(first).turn()==first,
                "Local hotseat game returns to the first player");
    }

    private static void pirateReactionPlaysFromHand(){
        RulesEngine e=fresh();
        RulesEngine.Instance pirate=seed(e,"pirate",RulesEngine.Zone.HAND);
        gain(e,1,"silver","discard");
        RulesEngine.Choice react=choice(e,1);
        check(react.prompt().equals("Play Pirate?"),"Pirate offers its Treasure-gain reaction");
        choose(e,"yes");
        check(e.zone(1,RulesEngine.Zone.PLAY).contains(pirate),"Pirate reaction plays it from hand");
        e.endTurn(1);
        e.startTurn(e.nextTurn(5),1,1);e.endTurn(2);
        e.startTurn(e.nextTurn(5),1,1);
        RulesEngine.Choice pick=choice(e,1);
        check(optionIds(pick).contains("gold"),"Pirate can gain a Treasure costing up to 6");
        choose(e,"gold");
        check(owns(e,RulesEngine.Zone.HAND,"gold"),"Pirate gains the Treasure to hand next turn");
    }
}
