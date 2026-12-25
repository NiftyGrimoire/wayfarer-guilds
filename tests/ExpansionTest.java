import com.wayfarer.guilds.core.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Focused interaction checks for Intrigue and Seaside second-edition cards. */
public final class ExpansionTest {
    private static CardCatalog catalog;
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    private static RulesEngine fresh(){
        RulesEngine e=new RulesEngine(catalog,new Random(73));
        e.addPlayer(1);e.addPlayer(2);
        for(Card c:catalog.cards())e.setSupply(c.id,Math.max(10,c.marketCopies));
        e.startTurn(e.nextTurn(5),1,1);
        return e;
    }
    private static RulesEngine.Instance seed(RulesEngine e,String id,RulesEngine.Zone zone){
        return e.seed(1,id,zone);
    }
    private static void play(RulesEngine e,RulesEngine.Instance card,boolean action){
        e.play(1,card.id(),1,action);
    }
    private static void choose(RulesEngine e,String... ids){
        RulesEngine.Choice c=e.pendingChoice(1);check(c!=null,"Expected a choice");
        e.submit(1,c.id(),Arrays.asList(ids));
    }
    public static void main(String[] args)throws Exception{
        try(InputStream in=Files.newInputStream(Path.of("app/src/main/assets/cards.json"))){
            catalog=CardCatalog.load(in);
        }
        String[] required={"baron","courtier","lurker","replace","pawn","patrol","astrolabe",
                "blockade","haven","island","outpost","pirate","sailor","sea-chart","tactician","wharf"};
        for(String id:required)check(catalog.byId(id)!=null,"Missing expansion card "+id);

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

        RulesEngine map=fresh();
        RulesEngine.Instance mapCard=seed(map,"treasure-map",RulesEngine.Zone.HAND);
        seed(map,"treasure-map",RulesEngine.Zone.HAND);
        play(map,mapCard,true);
        check(map.zone(1,RulesEngine.Zone.TRASH).size()==2&&map.zone(1,RulesEngine.Zone.DECK).size()==4,
                "Treasure Map trashes two maps and gains four Golds");

        System.out.println("PASS: Intrigue and Seaside second-edition cards");
    }
}
