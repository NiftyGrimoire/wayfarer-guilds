import com.wayfarer.guilds.core.*;
import java.util.*;
import java.nio.file.*;
import java.io.*;

public final class RulesTest {
    static void check(boolean b,String message){if(!b)throw new AssertionError(message);}
    static void rejects(Runnable r,String message){try{r.run();throw new AssertionError(message);}catch(IllegalArgumentException expected){}}
    static EffectSpec effect(String id,Object... inputs){
        Map<String,Object> args=new LinkedHashMap<>();for(int i=0;i<inputs.length;i+=2)args.put((String)inputs[i],inputs[i+1]);return new EffectSpec(id,args);
    }
    static Map<String,Object> raw(String id,Object... inputs){
        Map<String,Object> args=new LinkedHashMap<>();args.put("effect",id);for(int i=0;i<inputs.length;i+=2)args.put((String)inputs[i],inputs[i+1]);return args;
    }
    static final String FIXTURE="""
        {"schemaVersion":1,"catalogId":"rules-fixture","cards":[
         {"id":"ember","name":"Ember Relic","cost":1,"types":["relic"],"starterCopies":5,"description":"A test relic","play":[{"effect":"bonus","coins":2}]},
         {"id":"ward","name":"Crystal Ward","cost":4,"types":["reaction"],"marketCopies":5,"description":"Reaction fixture","play":[],
          "triggers":[{"event":"attack","timing":"before","zone":"hand","optional":true,"effects":[{"effect":"moveSelf","from":"hand","to":"discard"},{"effect":"cancelAttack"}]}]},
         {"id":"storm","name":"Stormcaller","cost":5,"types":["action"],"marketCopies":5,"description":"Attack fixture","play":[{"effect":"attack","effects":[{"effect":"move","from":"hand","to":"discard","count":1}]}]},
         {"id":"watch","name":"Night Watch","cost":5,"types":["duration"],"marketCopies":5,"description":"Delay fixture","play":[{"effect":"delay","turns":1,"hold":true,"effects":[{"effect":"bonus","coins":3}]}]},
         {"id":"cache","name":"Ancient Cache","cost":3,"types":["relic"],"marketCopies":5,"description":"Gain fixture","play":[],
          "triggers":[{"event":"gain","timing":"after","zone":"discard","effects":[{"effect":"bonus","renown":1}]}]},
         {"id":"chronicle","name":"Chronicler's Seal","cost":6,"types":["victory"],"marketCopies":5,"description":"Score fixture","play":[],
          "score":{"effect":"pointsPerDistinctName","type":"relic","per":1,"points":2,"base":1}}
        ]}
        """;
    static RulesEngine engine(int count) {
        RulesEngine e=new RulesEngine(CardCatalog.parse(FIXTURE),new Random(27));
        for(int i=1;i<=count;i++)e.addPlayer(i);
        for(Card c:e.catalog().cards())if(c.marketCopies>0)e.setSupply(c.id,c.marketCopies);
        e.validateCatalogHandlers();return e;
    }
    static List<EffectSpec> effects(EffectSpec... specs){return Arrays.asList(specs);}
    static void select(RulesEngine e,int player,String... ids){
        RulesEngine.Choice c=e.pendingChoice(player);check(c!=null,"Expected choice for "+player);e.submit(player,c.id(),Arrays.asList(ids));
    }
    public static void main(String[] args)throws Exception{
        CardCatalog real;try(InputStream data=Files.newInputStream(Path.of("app/src/main/assets/cards.json"))){real=CardCatalog.load(data);}
        check(real.cards().size()==16,"Original guild catalog plus six new basic definitions");
        check(real.byId("provision-pack").starterCopies==6,"Starter count retained");
        rejects(()->CardCatalog.parse(FIXTURE.replace("\"id\":\"ward\"","\"id\":\"ember\"")),"Duplicate IDs accepted");
        rejects(()->CardCatalog.parse(FIXTURE.replace("\"schemaVersion\":1","\"schemaVersion\":1,\"schemaVersion\":1")),"Duplicate keys accepted");
        CardCatalog unknown=CardCatalog.parse(FIXTURE.replace("\"effect\":\"bonus\"","\"effect\":\"unknown\""));
        rejects(()->new RulesEngine(unknown,new Random()).validateCatalogHandlers(),"Unknown handler accepted");

        // Blight is data-only: the existing attack, gain and fixed-score primitives handle it.
        Card blight=real.byId("blight");
        check(blight.cost==0&&blight.starterCopies==0&&blight.marketCopies==30&&blight.onPlay.isEmpty()&&!Game.canPlay(blight,2),"Blight definition");
        RulesEngine affliction=new RulesEngine(real,new Random(23));
        for(int i=1;i<=3;i++)affliction.addPlayer(i);
        affliction.setSupply("blight",2);
        affliction.resolve(1,effects(effect("attack","effects",List.of(raw("gain","id","blight")))));
        check(affliction.pile("blight")==0&&affliction.score(1)==0&&affliction.score(2)==-1&&affliction.score(3)==-1,"Attack grants one Blight per opponent");
        check(affliction.zone(2,RulesEngine.Zone.DISCARD).get(0).card()==blight,"Gained Blight goes to discard");
        affliction.resolve(1,effects(effect("attack","effects",List.of(raw("gain","id","blight")))));
        check(affliction.score(2)==-1&&affliction.score(3)==-1,"Empty pile does not create additional Blight");
        affliction.resolve(2,effects(effect("move","from","discard","to","trash","type","affliction","count",1)));
        RulesEngine.Choice trashBlight=affliction.pendingChoice(2);
        if(trashBlight!=null)affliction.submit(2,trashBlight.id(),List.of(trashBlight.options().get(0).id()));
        check(affliction.score(2)==0&&affliction.pile("blight")==0,"Trashed Blight no longer costs points");
        System.out.println("PASS: Blight definition, hostile gains, empty supply and trash scoring");

        RulesEngine battle=engine(3);
        RulesEngine.Instance storm=battle.seed(1,"storm",RulesEngine.Zone.HAND);
        RulesEngine.Instance ward=battle.seed(2,"ward",RulesEngine.Zone.HAND);
        RulesEngine.Instance protectedCard=battle.seed(2,"ember",RulesEngine.Zone.HAND);
        RulesEngine.Instance targetCard=battle.seed(3,"ember",RulesEngine.Zone.HAND);
        battle.play(1,storm.id(),1,false);
        RulesEngine.Choice reaction=battle.pendingChoice(2);
        check(reaction!=null&&battle.pendingChoice(1)==null&&battle.pendingChoice(3)==null,"Private reaction window");
        rejects(()->battle.submit(3,reaction.id(),List.of("yes")),"Wrong player answered");
        rejects(()->battle.submit(2,reaction.id(),List.of("bad")),"Invalid answer accepted");
        select(battle,2,"yes");
        check(battle.zone(2,RulesEngine.Zone.DISCARD).contains(ward),"Ward spent");
        check(battle.zone(2,RulesEngine.Zone.HAND).contains(protectedCard),"Only target protected");
        select(battle,3,Long.toString(targetCard.id()));
        check(battle.zone(3,RulesEngine.Zone.DISCARD).contains(targetCard),"Attack continues to other opponents");
        check(battle.pendingChoice(3)==null,"Resolution resumes");
        System.out.println("PASS: per-target attacks, reaction, private choice, rejection, continuation");

        RulesEngine turn=engine(2);
        RulesEngine.Instance duration=turn.seed(1,"watch",RulesEngine.Zone.HAND);
        turn.startTurn(turn.nextTurn(0),1,1);
        turn.play(1,duration.id(),1,false);
        turn.endTurn(1);
        check(turn.zone(1,RulesEngine.Zone.PLAY).contains(duration),"Duration held through cleanup");
        turn.startTurn(turn.nextTurn(0),1,1);turn.endTurn(2);
        turn.startTurn(turn.nextTurn(0),1,1);check(turn.resource(1,"coins")==3,"Delayed bonus fires next own turn");
        turn.resolve(1,effects(effect("extraTurn","handSize",2)));
        turn.endTurn(1);
        check(turn.zone(1,RulesEngine.Zone.DISCARD).contains(duration),"Duration released after resolution");
        RulesEngine.Turn extra=turn.nextTurn(5);
        check(extra.player()==1&&extra.extra()&&extra.handSize()==2,"An extra turn preserves normal order");
        turn.startTurn(extra,1,1);turn.endTurn(1);
        check(turn.nextTurn(5).player()==2,"Normal turn order resumes");
        System.out.println("PASS: held durations, delayed effects, cleanup, additional turn scheduling");

        RulesEngine purchase=engine(2);
        purchase.startTurn(purchase.nextTurn(0),1,1);
        purchase.resolve(1,effects(effect("bonus","coins",2),effect("modifyCost","type","relic","delta",-2)));
        check(purchase.cost(2,purchase.catalog().byId("cache"))==1,"Global reduction applies");
        purchase.buy(1,"cache");
        check(purchase.pile("cache")==4&&purchase.resource(1,"coins")==1&&purchase.resource(1,"buys")==0,"Buy atomically reserves pile and spends resources");
        check(purchase.resource(1,"renown")==1,"After-gain trigger");
        purchase.resolve(1,effects(effect("gain","type","relic","maxCost",1,"destination","deckTop")));
        select(purchase,1,"cache");
        check(purchase.zone(1,RulesEngine.Zone.DECK).get(0).card().id.equals("cache"),"Gain to filtered destination");
        purchase.resolve(1,effects(effect("token","name","vp","amount",3),effect("pileToken","id","cache","name","marker","amount",2)));
        check(purchase.token(1,"vp")==3&&purchase.pileToken("cache","marker")==2,"Tokens and pile counters");
        purchase.endTurn(1);check(purchase.cost(2,purchase.catalog().byId("cache"))==3,"Modifier clears at turn end");
        purchase.seed(1,"ember",RulesEngine.Zone.DECK);purchase.seed(1,"chronicle",RulesEngine.Zone.DISCARD);
        check(purchase.score(1)==9,"Score across zones, distinct names, fixed points and VP tokens");
        System.out.println("PASS: filtered gains, costs, buy/gain timing, destination, counters, scoring");

        RulesEngine shuffle=engine(2);
        RulesEngine.Instance bottom=shuffle.seed(1,"ember",RulesEngine.Zone.DECK);
        RulesEngine.Instance top=shuffle.seed(1,"cache",RulesEngine.Zone.DECK);
        shuffle.resolve(1,effects(effect("reorder","count",2,"public",false)));
        List<RulesEngine.Reveal> reveals=shuffle.drainReveals();check(reveals.size()==1&&reveals.get(0).viewer()==1,"Private inspection");
        select(shuffle,1,Long.toString(bottom.id()),Long.toString(top.id()));
        shuffle.resolve(1,effects(effect("draw","count",1)));
        check(shuffle.zone(1,RulesEngine.Zone.HAND).contains(bottom),"Ordered deck top");
        shuffle.resolve(1,effects(effect("move","from","hand","to","trash","count",1)));
        select(shuffle,1,Long.toString(bottom.id()));
        check(shuffle.zone(1,RulesEngine.Zone.TRASH).contains(bottom),"Trash tracks physical instance");
        shuffle.resolve(1,effects(effect("gainFromTrash","type","relic","destination","hand")));
        select(shuffle,1,Long.toString(bottom.id()));
        shuffle.resolve(1,effects(effect("playAgain","times",2,"type","relic")));
        select(shuffle,1,Long.toString(bottom.id()));
        check(shuffle.resource(1,"coins")==4&&shuffle.zone(1,RulesEngine.Zone.PLAY).size()==1,"Play twice without duplicating instance");
        System.out.println("PASS: reveal visibility, ordered selection, trash and recovery, repeated play");

        RulesEngine journey=engine(2);
        RulesEngine.Instance match=journey.seed(1,"cache",RulesEngine.Zone.DECK);
        RulesEngine.Instance miss=journey.seed(1,"ward",RulesEngine.Zone.DECK);
        journey.resolve(1,effects(effect("revealUntil","type","relic","matchTo","hand","otherTo","discard")));
        check(journey.zone(1,RulesEngine.Zone.HAND).contains(match)&&journey.zone(1,RulesEngine.Zone.DISCARD).contains(miss),"Reveal until matching, route physical cards");
        journey.startTurn(journey.nextTurn(0),1,1);
        journey.resolve(1,effects(effect("setAsideUntil","count",1,"turns",1,"hold",false)));
        select(journey,1,Long.toString(match.id()));
        check(journey.zone(1,RulesEngine.Zone.SET_ASIDE).contains(match),"Exact card set aside");
        journey.endTurn(1);journey.startTurn(journey.nextTurn(0),1,1);journey.endTurn(2);journey.startTurn(journey.nextTurn(0),1,1);
        check(journey.zone(1,RulesEngine.Zone.HAND).contains(match)&&journey.zone(1,RulesEngine.Zone.SET_ASIDE).isEmpty(),"Exact card returned on own turn");
        System.out.println("PASS: reveal-until filtering, persistent set-aside and precise return");

        RulesEngine custom=engine(2);
        custom.register("customTransfer",(c,s)->c.select(RulesEngine.Zone.HAND,RulesEngine.Filter.any(),1,1,false,
            cards->{if(!cards.isEmpty())c.transfer(cards.get(0),RulesEngine.Zone.HAND,2,RulesEngine.Zone.HAND,false);}));
        RulesEngine.Instance gift=custom.seed(1,"ember",RulesEngine.Zone.HAND);
        custom.resolve(1,effects(effect("customTransfer")));
        select(custom,1,Long.toString(gift.id()));
        check(custom.zone(2,RulesEngine.Zone.HAND).contains(gift),"Custom handler composes transfer primitive");
        check(custom.effectNames().size()>=25,"Primitive registry present");
        System.out.println("PASS: extensible handlers; "+custom.effectNames().size()+" registered including custom transfer");
    }
}
