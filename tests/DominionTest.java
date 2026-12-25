import com.wayfarer.guilds.core.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Focused rule checks for the Dominion base game second edition catalog. */
public final class DominionTest {
    private static CardCatalog catalog;
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    private static RulesEngine fresh(){
        RulesEngine e=new RulesEngine(catalog,new Random(41));
        e.addPlayer(1);e.addPlayer(2);
        for(Card card:catalog.cards())e.setSupply(card.id,Math.max(10,card.marketCopies));
        return e;
    }
    private static RulesEngine started(){
        RulesEngine e=fresh();e.startTurn(e.nextTurn(5),1,1);return e;
    }
    private static RulesEngine.Instance seed(RulesEngine e,int player,String id,RulesEngine.Zone zone){
        return e.seed(player,id,zone);
    }
    private static void play(RulesEngine e,int player,RulesEngine.Instance card,boolean action){
        e.play(player,card.id(),1,action);
    }
    private static List<String> optionIds(RulesEngine e,int player){
        RulesEngine.Choice choice=e.pendingChoice(player);
        check(choice!=null,"Expected pending choice for "+player);
        List<String> ids=new ArrayList<>();
        for(RulesEngine.Option option:choice.options())ids.add(option.id());
        return ids;
    }
    private static void choose(RulesEngine e,int player,String... ids){
        RulesEngine.Choice choice=e.pendingChoice(player);
        check(choice!=null,"Expected pending choice for "+player);
        e.submit(player,choice.id(),Arrays.asList(ids));
    }
    private static void chooseEmpty(RulesEngine e,int player){
        RulesEngine.Choice choice=e.pendingChoice(player);
        check(choice!=null,"Expected pending choice for "+player);
        e.submit(player,choice.id(),Collections.emptyList());
    }
    private static boolean owns(RulesEngine e,int player,RulesEngine.Zone zone,String id){
        for(RulesEngine.Instance card:e.zone(player,zone))if(card.card().id.equals(id))return true;
        return false;
    }
    public static void main(String[] args)throws Exception{
        try(InputStream in=Files.newInputStream(Path.of("app/src/main/assets/cards.json"))){catalog=CardCatalog.load(in);}
        check(catalog.cards().size()==86,"All base, Intrigue, and Seaside second edition cards present");

        RulesEngine merchant=started();
        RulesEngine.Instance merchantCard=seed(merchant,1,"merchant",RulesEngine.Zone.HAND);
        RulesEngine.Instance silver1=seed(merchant,1,"silver",RulesEngine.Zone.HAND);
        RulesEngine.Instance silver2=seed(merchant,1,"silver",RulesEngine.Zone.HAND);
        RulesEngine.Instance drawn=seed(merchant,1,"copper",RulesEngine.Zone.DECK);
        play(merchant,1,merchantCard,true);
        check(merchant.zone(1,RulesEngine.Zone.HAND).contains(drawn),"Merchant draws a card");
        check(merchant.resource(1,"actions")==1,"Merchant gives an action");
        play(merchant,1,silver1,false);
        check(merchant.resource(1,"coins")==3,"First Silver gets Merchant bonus");
        play(merchant,1,silver2,false);
        check(merchant.resource(1,"coins")==5,"Later Silver gets no Merchant bonus");
        RulesEngine lateMerchant=fresh();lateMerchant.startTurn(lateMerchant.nextTurn(5),1,1);
        RulesEngine.Instance s1=seed(lateMerchant,1,"silver",RulesEngine.Zone.HAND);
        RulesEngine.Instance m1=seed(lateMerchant,1,"merchant",RulesEngine.Zone.HAND);
        RulesEngine.Instance s2=seed(lateMerchant,1,"silver",RulesEngine.Zone.HAND);
        play(lateMerchant,1,s1,false);play(lateMerchant,1,m1,true);play(lateMerchant,1,s2,false);
        check(lateMerchant.resource(1,"coins")==4,"Merchant after first Silver gives no bonus");
        System.out.println("PASS: Merchant and Silver timing");

        RulesEngine harbinger=started();
        RulesEngine.Instance harbingerCard=seed(harbinger,1,"harbinger",RulesEngine.Zone.HAND);
        RulesEngine.Instance harbingerDraw=seed(harbinger,1,"copper",RulesEngine.Zone.DECK);
        RulesEngine.Instance harbingerDiscard=seed(harbinger,1,"silver",RulesEngine.Zone.DISCARD);
        play(harbinger,1,harbingerCard,true);
        check(harbinger.zone(1,RulesEngine.Zone.HAND).contains(harbingerDraw),"Harbinger draws a card");
        choose(harbinger,1,String.valueOf(harbingerDiscard.id()));
        check(harbinger.zone(1,RulesEngine.Zone.DECK).contains(harbingerDiscard)
                && !harbinger.zone(1,RulesEngine.Zone.DISCARD).contains(harbingerDiscard),
                "Harbinger puts a discard pile card onto the deck");
        System.out.println("PASS: Harbinger draw and discard-to-deck");

        RulesEngine cellar=started();
        RulesEngine.Instance cellarCard=seed(cellar,1,"cellar",RulesEngine.Zone.HAND);
        RulesEngine.Instance c1=seed(cellar,1,"copper",RulesEngine.Zone.HAND);
        RulesEngine.Instance c2=seed(cellar,1,"copper",RulesEngine.Zone.HAND);
        RulesEngine.Instance draw1=seed(cellar,1,"silver",RulesEngine.Zone.DECK);
        RulesEngine.Instance draw2=seed(cellar,1,"gold",RulesEngine.Zone.DECK);
        play(cellar,1,cellarCard,true);
        check(cellar.resource(1,"actions")==1,"Cellar gives an action");
        choose(cellar,1,String.valueOf(c1.id()),String.valueOf(c2.id()));
        check(owns(cellar,1,RulesEngine.Zone.DISCARD,"copper"),"Cellar discards chosen cards");
        check(cellar.zone(1,RulesEngine.Zone.HAND).contains(draw1)&&cellar.zone(1,RulesEngine.Zone.HAND).contains(draw2),
                "Cellar draws the number discarded");
        System.out.println("PASS: Cellar discard then draw");

        RulesEngine moat=started();
        RulesEngine.Instance witch=seed(moat,1,"witch",RulesEngine.Zone.HAND);
        RulesEngine.Instance moatCard=seed(moat,2,"moat",RulesEngine.Zone.HAND);
        seed(moat,1,"copper",RulesEngine.Zone.DECK);seed(moat,1,"copper",RulesEngine.Zone.DECK);
        play(moat,1,witch,true);
        check(moat.pendingChoice(2)!=null,"Moat offers an attack reaction");
        choose(moat,2,"yes");
        check(moat.zone(2,RulesEngine.Zone.HAND).contains(moatCard),"Revealed Moat stays in hand");
        check(!owns(moat,2,RulesEngine.Zone.DISCARD,"curse"),"Moat cancels the Curse gain");
        check(moat.pile("curse")==30,"Curse pile untouched");
        RulesEngine cursed=fresh();cursed.startTurn(cursed.nextTurn(5),1,1);
        RulesEngine.Instance witch2=seed(cursed,1,"witch",RulesEngine.Zone.HAND);
        play(cursed,1,witch2,true);
        check(owns(cursed,2,RulesEngine.Zone.DISCARD,"curse")&&cursed.pile("curse")==29,"Witch gives each opponent a Curse");
        System.out.println("PASS: Moat reaction and Witch attack");

        RulesEngine workshop=started();
        RulesEngine.Instance workshopCard=seed(workshop,1,"workshop",RulesEngine.Zone.HAND);
        play(workshop,1,workshopCard,true);
        check(optionIds(workshop,1).contains("silver"),"Workshop can gain a card costing up to 4");
        choose(workshop,1,"silver");
        check(owns(workshop,1,RulesEngine.Zone.DISCARD,"silver"),"Workshop gains to discard");
        System.out.println("PASS: Workshop gain choice");

        RulesEngine remodel=started();
        RulesEngine.Instance remodelCard=seed(remodel,1,"remodel",RulesEngine.Zone.HAND);
        RulesEngine.Instance estate=seed(remodel,1,"estate",RulesEngine.Zone.HAND);
        play(remodel,1,remodelCard,true);
        choose(remodel,1,String.valueOf(estate.id()));
        check(optionIds(remodel,1).contains("smithy"),"Remodel offers cards costing up to 2 more");
        choose(remodel,1,"smithy");
        check(owns(remodel,1,RulesEngine.Zone.TRASH,"estate"),"Remodel trashes the selected card");
        check(owns(remodel,1,RulesEngine.Zone.DISCARD,"smithy"),"Remodel gains the chosen card");
        System.out.println("PASS: Remodel trash and gain");

        RulesEngine mine=started();
        RulesEngine.Instance mineCard=seed(mine,1,"mine",RulesEngine.Zone.HAND);
        RulesEngine.Instance copper=seed(mine,1,"copper",RulesEngine.Zone.HAND);
        play(mine,1,mineCard,true);
        choose(mine,1,String.valueOf(copper.id()));
        check(optionIds(mine,1).contains("silver"),"Mine offers a Treasure costing up to 3 more");
        choose(mine,1,"silver");
        check(owns(mine,1,RulesEngine.Zone.TRASH,"copper")&&owns(mine,1,RulesEngine.Zone.HAND,"silver"),
                "Mine trashes Copper and gains Silver to hand");
        System.out.println("PASS: Mine trash and gain to hand");

        RulesEngine library=started();
        RulesEngine.Instance libraryCard=seed(library,1,"library",RulesEngine.Zone.HAND);
        for(int i=0;i<8;i++)seed(library,1,"copper",RulesEngine.Zone.DECK);
        seed(library,1,"smithy",RulesEngine.Zone.DECK);
        play(library,1,libraryCard,true);
        check(library.pendingChoice(1)!=null,"Library asks whether to set aside an Action");
        choose(library,1,"yes");
        check(library.zone(1,RulesEngine.Zone.HAND).size()==7,"Library draws until seven cards in hand");
        check(owns(library,1,RulesEngine.Zone.DISCARD,"smithy"),"Skipped Action is discarded after drawing");
        System.out.println("PASS: Library draws to seven and discards skipped Actions");

        RulesEngine sentry=started();
        RulesEngine.Instance sentryCard=seed(sentry,1,"sentry",RulesEngine.Zone.HAND);
        RulesEngine.Instance drawnBySentry=seed(sentry,1,"estate",RulesEngine.Zone.DECK);
        RulesEngine.Instance copperTop=seed(sentry,1,"copper",RulesEngine.Zone.DECK);
        RulesEngine.Instance silverTop=seed(sentry,1,"silver",RulesEngine.Zone.DECK);
        // silverTop is drawn by Sentry's +1 card; remaining inspected cards are copperTop and drawnBySentry.
        play(sentry,1,sentryCard,true);
        check(sentry.zone(1,RulesEngine.Zone.HAND).contains(silverTop),"Sentry draws one card first");
        choose(sentry,1,String.valueOf(copperTop.id()));
        chooseEmpty(sentry,1);
        choose(sentry,1,String.valueOf(drawnBySentry.id()));
        check(owns(sentry,1,RulesEngine.Zone.TRASH,"copper"),"Sentry trashes chosen card");
        check(sentry.zone(1,RulesEngine.Zone.DECK).contains(drawnBySentry),"Sentry returns remaining card to deck");
        System.out.println("PASS: Sentry inspect, trash and reorder");

        RulesEngine bandit=started();
        RulesEngine.Instance banditCard=seed(bandit,1,"bandit",RulesEngine.Zone.HAND);
        seed(bandit,2,"gold",RulesEngine.Zone.DECK);
        seed(bandit,2,"copper",RulesEngine.Zone.DECK);
        play(bandit,1,banditCard,true);
        check(owns(bandit,1,RulesEngine.Zone.DISCARD,"gold"),"Bandit gains Gold");
        check(owns(bandit,2,RulesEngine.Zone.TRASH,"gold")&&owns(bandit,2,RulesEngine.Zone.DISCARD,"copper"),
                "Bandit trashes revealed non-Copper Treasure and discards the rest");
        System.out.println("PASS: Bandit attack");

        RulesEngine militia=started();
        RulesEngine.Instance militiaCard=seed(militia,1,"militia",RulesEngine.Zone.HAND);
        List<RulesEngine.Instance> enemyHand=new ArrayList<>();
        for(int i=0;i<5;i++)enemyHand.add(seed(militia,2,"copper",RulesEngine.Zone.HAND));
        play(militia,1,militiaCard,true);
        check(militia.resource(1,"coins")==2,"Militia gives 2 coins");
        choose(militia,2,String.valueOf(enemyHand.get(0).id()),String.valueOf(enemyHand.get(1).id()));
        check(militia.zone(2,RulesEngine.Zone.HAND).size()==3&&militia.zone(2,RulesEngine.Zone.DISCARD).size()==2,
                "Militia discards down to three");
        System.out.println("PASS: Militia attack");

        RulesEngine bureaucrat=started();
        RulesEngine.Instance bureaucratCard=seed(bureaucrat,1,"bureaucrat",RulesEngine.Zone.HAND);
        RulesEngine.Instance enemyEstate=seed(bureaucrat,2,"estate",RulesEngine.Zone.HAND);
        seed(bureaucrat,2,"copper",RulesEngine.Zone.HAND);
        play(bureaucrat,1,bureaucratCard,true);
        check(owns(bureaucrat,1,RulesEngine.Zone.DECK,"silver"),"Bureaucrat gains Silver onto deck");
        choose(bureaucrat,2,String.valueOf(enemyEstate.id()));
        check(owns(bureaucrat,2,RulesEngine.Zone.DECK,"estate")&&!owns(bureaucrat,2,RulesEngine.Zone.HAND,"estate"),
                "Bureaucrat puts opponent Victory card onto deck");
        System.out.println("PASS: Bureaucrat attack");

        RulesEngine throne=started();
        RulesEngine.Instance throneCard=seed(throne,1,"throne-room",RulesEngine.Zone.HAND);
        RulesEngine.Instance smithy=seed(throne,1,"smithy",RulesEngine.Zone.HAND);
        for(int i=0;i<6;i++)seed(throne,1,"copper",RulesEngine.Zone.DECK);
        play(throne,1,throneCard,true);
        choose(throne,1,String.valueOf(smithy.id()));
        check(throne.zone(1,RulesEngine.Zone.HAND).size()==6&&owns(throne,1,RulesEngine.Zone.PLAY,"smithy"),
                "Throne Room plays Smithy twice");
        System.out.println("PASS: Throne Room repeated play");

        RulesEngine vassal=started();
        RulesEngine.Instance vassalCard=seed(vassal,1,"vassal",RulesEngine.Zone.HAND);
        seed(vassal,1,"copper",RulesEngine.Zone.DECK);
        seed(vassal,1,"smithy",RulesEngine.Zone.DECK);
        play(vassal,1,vassalCard,true);
        check(vassal.resource(1,"coins")==2,"Vassal gives 2 coins");
        choose(vassal,1,"yes");
        check(owns(vassal,1,RulesEngine.Zone.PLAY,"smithy")&&owns(vassal,1,RulesEngine.Zone.HAND,"copper"),
                "Vassal may play a discarded Action");
        System.out.println("PASS: Vassal top-card play");

        RulesEngine moneylender=started();
        RulesEngine.Instance mlCard=seed(moneylender,1,"moneylender",RulesEngine.Zone.HAND);
        RulesEngine.Instance mlCopper=seed(moneylender,1,"copper",RulesEngine.Zone.HAND);
        play(moneylender,1,mlCard,true);
        choose(moneylender,1,String.valueOf(mlCopper.id()));
        check(moneylender.resource(1,"coins")==3&&owns(moneylender,1,RulesEngine.Zone.TRASH,"copper"),
                "Moneylender trashes Copper for 3 coins");
        System.out.println("PASS: Moneylender optional Copper trash");

        RulesEngine chapel=started();
        RulesEngine.Instance chapelCard=seed(chapel,1,"chapel",RulesEngine.Zone.HAND);
        List<RulesEngine.Instance> chapelCoppers=new ArrayList<>();
        for(int i=0;i<5;i++)chapelCoppers.add(seed(chapel,1,"copper",RulesEngine.Zone.HAND));
        play(chapel,1,chapelCard,true);
        check(chapel.pendingChoice(1).max()==4,"Chapel permits up to four cards");
        choose(chapel,1,String.valueOf(chapelCoppers.get(0).id()),String.valueOf(chapelCoppers.get(1).id()),
                String.valueOf(chapelCoppers.get(2).id()),String.valueOf(chapelCoppers.get(3).id()));
        check(chapel.zone(1,RulesEngine.Zone.TRASH).size()==4&&chapel.zone(1,RulesEngine.Zone.HAND).size()==1,
                "Chapel trashes up to four cards");
        System.out.println("PASS: Chapel trash up to four");

        RulesEngine artisan=started();
        RulesEngine.Instance artisanCard=seed(artisan,1,"artisan",RulesEngine.Zone.HAND);
        play(artisan,1,artisanCard,true);
        choose(artisan,1,"silver");
        choose(artisan,1,optionIds(artisan,1).get(0));
        check(owns(artisan,1,RulesEngine.Zone.DECK,"silver"),"Artisan gains to hand then puts a card on deck");
        System.out.println("PASS: Artisan gain and top-deck");

        RulesEngine council=started();
        RulesEngine.Instance councilCard=seed(council,1,"council-room",RulesEngine.Zone.HAND);
        for(int i=0;i<4;i++)seed(council,1,"copper",RulesEngine.Zone.DECK);
        seed(council,2,"copper",RulesEngine.Zone.DECK);
        play(council,1,councilCard,true);
        check(council.zone(1,RulesEngine.Zone.HAND).size()==4&&council.resource(1,"buys")==2,
                "Council Room draws four and gives a buy");
        check(council.zone(2,RulesEngine.Zone.HAND).size()==1,"Council Room lets opponents draw");
        System.out.println("PASS: Council Room bonus");

        RulesEngine poacher=started();
        RulesEngine.Instance poacherCard=seed(poacher,1,"poacher",RulesEngine.Zone.HAND);
        RulesEngine.Instance pCopper=seed(poacher,1,"copper",RulesEngine.Zone.HAND);
        seed(poacher,1,"silver",RulesEngine.Zone.DECK);
        poacher.setSupply("curse",0);
        play(poacher,1,poacherCard,true);
        check(poacher.resource(1,"coins")==1&&poacher.resource(1,"actions")==1,"Poacher gives coin and action");
        choose(poacher,1,String.valueOf(pCopper.id()));
        check(owns(poacher,1,RulesEngine.Zone.DISCARD,"copper"),"Poacher discards per empty pile");
        System.out.println("PASS: Poacher empty-pile discard");

        RulesEngine gardens=started();
        seed(gardens,1,"gardens",RulesEngine.Zone.DECK);
        for(int i=0;i<9;i++)seed(gardens,1,"copper",RulesEngine.Zone.DECK);
        check(gardens.score(1)==1,"Gardens scores one point per ten owned cards");
        System.out.println("PASS: Gardens scoring");

        RulesEngine vassalDiscard=started();
        RulesEngine.Instance vd=seed(vassalDiscard,1,"vassal",RulesEngine.Zone.HAND);
        RulesEngine.Instance vdc=seed(vassalDiscard,1,"copper",RulesEngine.Zone.DECK);
        play(vassalDiscard,1,vd,true);
        check(vassalDiscard.zone(1,RulesEngine.Zone.DISCARD).contains(vdc)&&vassalDiscard.pendingChoice(1)==null,
                "Vassal discards a non-Action top card");
        System.out.println("PASS: Vassal non-Action discard");

        RulesEngine banditChoice=started();
        RulesEngine.Instance bc=seed(banditChoice,1,"bandit",RulesEngine.Zone.HAND);
        RulesEngine.Instance bGold=seed(banditChoice,2,"gold",RulesEngine.Zone.DECK);
        RulesEngine.Instance bSilver=seed(banditChoice,2,"silver",RulesEngine.Zone.DECK);
        play(banditChoice,1,bc,true);
        check(banditChoice.pendingChoice(2)!=null,"Bandit offers a choice between two non-Copper Treasures");
        choose(banditChoice,2,String.valueOf(bGold.id()));
        check(owns(banditChoice,2,RulesEngine.Zone.TRASH,"gold")&&owns(banditChoice,2,RulesEngine.Zone.DISCARD,"silver"),
                "Bandit trashes the chosen Treasure and discards the other");
        System.out.println("PASS: Bandit treasure choice");
    }
}
