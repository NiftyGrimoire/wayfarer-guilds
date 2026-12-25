package com.wayfarer.guilds.core;

import java.util.*;

/** Handlers for the Intrigue and Seaside second-edition kingdom cards. */
final class ExpansionEffects {
    private ExpansionEffects() {}
    private static EffectSpec effect(String id,Object... values) {
        Map<String,Object> p=new LinkedHashMap<>();
        for(int i=0;i<values.length;i+=2)p.put((String)values[i],values[i+1]);
        return new EffectSpec(id,p);
    }
    private static final List<RulesEngine.Option> YES_NO=Arrays.asList(
            new RulesEngine.Option("yes","Yes"),new RulesEngine.Option("no","No"));

    static void install(RulesEngine e) {
        e.register("baron",ExpansionEffects::baron);
        e.register("pawn",ExpansionEffects::pawn);
        e.register("conspirator",ExpansionEffects::conspirator);
        e.register("courtier",ExpansionEffects::courtier);
        e.register("diplomat",ExpansionEffects::diplomat);
        e.register("diplomatReaction",ExpansionEffects::diplomatReaction);
        e.register("ironworks",ExpansionEffects::ironworks);
        e.register("lurker",ExpansionEffects::lurker);
        e.register("masquerade",ExpansionEffects::masquerade);
        e.register("mill",ExpansionEffects::mill);
        e.register("miningVillage",ExpansionEffects::miningVillage);
        e.register("minion",ExpansionEffects::minion);
        e.register("minionAttack",ExpansionEffects::minionAttack);
        e.register("nobles",ExpansionEffects::nobles);
        e.register("patrol",ExpansionEffects::patrol);
        e.register("replace",ExpansionEffects::replace);
        e.register("secretPassage",ExpansionEffects::secretPassage);
        e.register("shantyTown",ExpansionEffects::shantyTown);
        e.register("steward",ExpansionEffects::steward);
        e.register("swindler",ExpansionEffects::swindler);
        e.register("torturer",ExpansionEffects::torturer);
        e.register("tradingPost",ExpansionEffects::tradingPost);
        e.register("upgrade",ExpansionEffects::upgrade);
        e.register("wishingWell",ExpansionEffects::wishingWell);
        e.register("blockade",ExpansionEffects::blockade);
        e.register("haven",ExpansionEffects::haven);
        e.register("cutpurse",ExpansionEffects::cutpurse);
        e.register("cutpurseAttack",ExpansionEffects::cutpurseAttack);
        e.register("monkey",ExpansionEffects::monkey);
        e.register("island",ExpansionEffects::island);
        e.register("nativeVillage",ExpansionEffects::nativeVillage);
        e.register("tactician",ExpansionEffects::tactician);
        e.register("outpost",ExpansionEffects::outpost);
        e.register("sailor",ExpansionEffects::sailor);
        e.register("seaChart",ExpansionEffects::seaChart);
        e.register("treasureMap",ExpansionEffects::treasureMap);
        e.register("salvager",ExpansionEffects::salvager);
        e.register("smugglers",ExpansionEffects::smugglers);
        e.register("lookout",ExpansionEffects::lookout);
        e.register("pirate",ExpansionEffects::pirate);
        e.register("pirateReaction",ExpansionEffects::pirateReaction);
        e.register("sailorReaction",ExpansionEffects::sailorReaction);
        e.register("corsairReaction",ExpansionEffects::corsairReaction);
        e.register("monkeyReaction",ExpansionEffects::monkeyReaction);
        e.register("tacticianDiscard",ExpansionEffects::tacticianDiscard);
        e.register("durationDiscard",ExpansionEffects::durationDiscard);
        e.register("treasuryEnd",ExpansionEffects::treasuryEnd);
        e.register("gainTreasure",ExpansionEffects::gainTreasure);
    }
    private static RulesEngine.Filter any(){return RulesEngine.Filter.any();}
    private static void gainChoice(RulesEngine.Context c,RulesEngine.Filter f,String destination,boolean optional,
                                   java.util.function.Consumer<String> gained) {
        List<RulesEngine.Option> options=new ArrayList<>();
        for(String id:c.engine().supplyIds())if(c.engine().pile(id)>0&&f.accepts(c.engine().catalog().byId(id),c.engine().cost(c.actor,c.engine().catalog().byId(id))))
            options.add(new RulesEngine.Option(id,c.engine().catalog().byId(id).title));
        c.choose("Gain a card",options,optional?0:1,1,false,ids->{
            if(!ids.isEmpty()){gained.accept(ids.get(0));c.gain(ids.get(0),RulesEngine.Zone.DISCARD,false);}
        });
    }
    private static void discard(RulesEngine.Context c,int count,boolean optional,Runnable after) {
        int n=Math.min(count,c.engine().zone(c.actor,RulesEngine.Zone.HAND).size());
        if(n==0){after.run();return;}
        c.select(RulesEngine.Zone.HAND,any(),optional?0:n,n,false,cards->{
            if(after!=null)c.after(after);
            c.moveAll(cards,RulesEngine.Zone.HAND,RulesEngine.Zone.DISCARD,false);
        });
    }
    private static void baron(RulesEngine.Context c,EffectSpec s) {
        s.keys();c.bonus("buys",1);
        List<RulesEngine.Instance> estates=new ArrayList<>();
        for(RulesEngine.Instance i:c.engine().zone(c.actor,RulesEngine.Zone.HAND))if(i.card().id.equals("estate"))estates.add(i);
        c.choose("Discard an Estate for +4 coins?",YES_NO,1,1,false,ids->{
            if(ids.get(0).equals("yes")&&!estates.isEmpty()){c.move(estates.get(0),RulesEngine.Zone.HAND,RulesEngine.Zone.DISCARD,false);c.bonus("coins",4);}
            else if(c.engine().pile("estate")>0)c.gain("estate",RulesEngine.Zone.DISCARD,false);
        });
    }
    private static void conspirator(RulesEngine.Context c,EffectSpec s) {
        s.keys();c.bonus("coins",2);
        if(c.engine().playedActions(c.actor)>=3){c.draw(1);c.bonus("actions",1);}
    }
    private static void pawn(RulesEngine.Context c,EffectSpec s) {
        s.keys();List<RulesEngine.Option> opts=Arrays.asList(new RulesEngine.Option("card","+1 Card"),
                new RulesEngine.Option("action","+1 Action"),new RulesEngine.Option("buy","+1 Buy"),
                new RulesEngine.Option("coin","+1 Coin"));
        c.choose("Choose two different Pawn benefits",opts,2,2,false,ids->{
            for(String id:ids)if(id.equals("card"))c.draw(1);else if(id.equals("action"))c.bonus("actions",1);
            else if(id.equals("buy"))c.bonus("buys",1);else c.bonus("coins",1);
        });
    }
    private static void courtier(RulesEngine.Context c,EffectSpec s) {
        s.keys();List<RulesEngine.Instance> hand=c.engine().zone(c.actor,RulesEngine.Zone.HAND);
        if(hand.isEmpty())return;
        c.selectCards(hand,"Reveal a card",1,1,false,chosen->{
            RulesEngine.Instance card=chosen.get(0);int types=card.card().types.size();
            List<RulesEngine.Option> opts=Arrays.asList(new RulesEngine.Option("action","+1 Action"),
                    new RulesEngine.Option("buy","+1 Buy"),new RulesEngine.Option("coins","+3 Coins"),
                    new RulesEngine.Option("gold","Gain a Gold"));
            c.choose("Choose "+types+" different benefits",opts,types,types,false,ids->{
                for(String id:ids)if(id.equals("action"))c.bonus("actions",1);
                else if(id.equals("buy"))c.bonus("buys",1);
                else if(id.equals("coins"))c.bonus("coins",3);
                else if(id.equals("gold")&&c.engine().pile("gold")>0)c.gain("gold",RulesEngine.Zone.DISCARD,false);
            });
        });
    }
    private static void diplomat(RulesEngine.Context c,EffectSpec s) {
        s.keys();c.draw(2);
        if(c.engine().zone(c.actor,RulesEngine.Zone.HAND).size()<=5)c.bonus("actions",2);
    }
    private static void diplomatReaction(RulesEngine.Context c,EffectSpec s) {
        s.keys();if(c.engine().zone(c.actor,RulesEngine.Zone.HAND).size()<5)return;
        c.draw(2);discard(c,3,true,null);
    }
    private static void ironworks(RulesEngine.Context c,EffectSpec s) {
        s.keys();gainChoice(c,new RulesEngine.Filter("",0,4,""),"discard",false,id->{
            Card card=c.engine().catalog().byId(id);
            if(card.types.contains("action"))c.bonus("actions",1);
            if(card.types.contains("treasure"))c.bonus("coins",1);
            if(card.types.contains("victory"))c.draw(1);
        });
    }
    private static void lurker(RulesEngine.Context c,EffectSpec s) {
        s.keys();c.bonus("actions",1);
        c.choose("Choose Lurker benefit",Arrays.asList(new RulesEngine.Option("trash","Trash an Action from Supply"),
                new RulesEngine.Option("gain","Gain an Action from Trash")),1,1,false,ids->{
            if(ids.get(0).equals("trash")){
                List<RulesEngine.Option> options=new ArrayList<>();
                for(String id:c.engine().supplyIds()){Card card=c.engine().catalog().byId(id);if(c.engine().pile(id)>0&&card.types.contains("action"))options.add(new RulesEngine.Option(id,card.title));}
                c.choose("Trash an Action from Supply",options,0,1,false,chosen->{if(!chosen.isEmpty())c.removeSupply(chosen.get(0));});
            }else c.selectCards(c.engine().zone(c.actor,RulesEngine.Zone.TRASH),"Gain an Action from Trash",0,1,false,chosen->{
                if(!chosen.isEmpty())c.gainFromTrash(chosen.get(0),RulesEngine.Zone.DISCARD);
            });
        });
    }
    private static void masquerade(RulesEngine.Context c,EffectSpec s) {
        s.keys();c.draw(2);passMasquerade(c,0,new ArrayList<>(),new ArrayList<>());
    }
    private static void passMasquerade(RulesEngine.Context c,int n,List<RulesEngine.Instance> cards,List<Integer> owners) {
        List<Integer> ids=c.players();if(n>=ids.size()){
            for(int i=0;i<cards.size();i++){int to=ids.get((owners.get(i)+1)%ids.size());c.forPlayer(owners.get(i)).transfer(cards.get(i),RulesEngine.Zone.HAND,to,RulesEngine.Zone.HAND,false);}
            c.select(RulesEngine.Zone.HAND,any(),0,1,false,chosen->{
                if(!chosen.isEmpty())c.move(chosen.get(0),RulesEngine.Zone.HAND,RulesEngine.Zone.TRASH,false);
            });
            return;
        }
        int owner=ids.get(n);RulesEngine.Context target=c.forPlayer(owner);
        if(target.engine().zone(owner,RulesEngine.Zone.HAND).isEmpty()){passMasquerade(c,n+1,cards,owners);return;}
        target.select(RulesEngine.Zone.HAND,any(),1,1,false,chosen->{
            if(!chosen.isEmpty()){cards.add(chosen.get(0));owners.add(n);}
            passMasquerade(c,n+1,cards,owners);
        });
    }
    private static void mill(RulesEngine.Context c,EffectSpec s){s.keys();c.draw(1);c.bonus("actions",1);discard(c,2,true,()->c.bonus("coins",2));}
    private static void miningVillage(RulesEngine.Context c,EffectSpec s){s.keys();c.draw(1);c.bonus("actions",2);c.choose("Trash Mining Village for +2 coins?",YES_NO,1,1,false,ids->{if(ids.get(0).equals("yes")){c.move(c.source,RulesEngine.Zone.PLAY,RulesEngine.Zone.TRASH,false);c.bonus("coins",2);}});}
    private static void minion(RulesEngine.Context c,EffectSpec s){s.keys();c.bonus("actions",1);c.choose("Choose Minion benefit",Arrays.asList(new RulesEngine.Option("coins","+2 Coins"),new RulesEngine.Option("attack","Discard hand and draw 4")),1,1,false,ids->{if(ids.get(0).equals("coins"))c.bonus("coins",2);else{discard(c,c.engine().zone(c.actor,RulesEngine.Zone.HAND).size(),false,()->{c.draw(4);c.attack(Collections.singletonList(effect("minionAttack")));});}});}
    private static void minionAttack(RulesEngine.Context c,EffectSpec s){if(c.engine().zone(c.actor,RulesEngine.Zone.HAND).size()<5)return;discard(c,c.engine().zone(c.actor,RulesEngine.Zone.HAND).size(),false,()->c.draw(4));}
    private static void nobles(RulesEngine.Context c,EffectSpec s){s.keys();c.choose("Choose Nobles benefit",Arrays.asList(new RulesEngine.Option("cards","+3 Cards"),new RulesEngine.Option("actions","+2 Actions")),1,1,false,ids->{if(ids.get(0).equals("cards"))c.draw(3);else c.bonus("actions",2);});}
    private static void patrol(RulesEngine.Context c,EffectSpec s){s.keys();c.draw(3);List<RulesEngine.Instance> top=c.inspectTop(4,false);List<RulesEngine.Instance> keep=new ArrayList<>(),take=new ArrayList<>();for(RulesEngine.Instance i:top)if(i.card().types.contains("victory")||i.card().types.contains("curse"))take.add(i);else keep.add(i);c.after(()->c.selectCards(keep,"Order remaining cards",keep.size(),keep.size(),true,x->c.moveAll(x,RulesEngine.Zone.DECK,RulesEngine.Zone.DECK,false)));c.moveAll(take,RulesEngine.Zone.DECK,RulesEngine.Zone.HAND,false);}
    private static void replace(RulesEngine.Context c,EffectSpec s){s.keys();c.select(RulesEngine.Zone.HAND,any(),1,1,false,chosen->{RulesEngine.Instance old=chosen.get(0);int max=c.engine().cost(c.actor,old.card())+2;c.move(old,RulesEngine.Zone.HAND,RulesEngine.Zone.TRASH,false);List<RulesEngine.Option> opts=new ArrayList<>();for(String id:c.engine().supplyIds()){Card card=c.engine().catalog().byId(id);if(c.engine().pile(id)>0&&c.engine().cost(c.actor,card)<=max)opts.add(new RulesEngine.Option(id,card.title));}c.choose("Gain a replacement card",opts,1,1,false,ids->{Card card=c.engine().catalog().byId(ids.get(0));c.gain(ids.get(0),card.types.contains("action")||card.types.contains("treasure")?RulesEngine.Zone.DECK:RulesEngine.Zone.DISCARD,false);if(card.types.contains("victory"))c.attack(Collections.singletonList(effect("gain","id","curse","destination","discard")));});});}
    private static void secretPassage(RulesEngine.Context c,EffectSpec s){s.keys();c.draw(2);c.bonus("actions",1);c.select(RulesEngine.Zone.HAND,any(),0,1,false,cards->{if(!cards.isEmpty())c.move(cards.get(0),RulesEngine.Zone.HAND,RulesEngine.Zone.DECK,false);});}
    private static void shantyTown(RulesEngine.Context c,EffectSpec s){s.keys();c.bonus("actions",2);boolean action=false;for(RulesEngine.Instance i:c.engine().zone(c.actor,RulesEngine.Zone.HAND))if(i.card().types.contains("action"))action=true;if(!action)c.draw(2);}
    private static void steward(RulesEngine.Context c,EffectSpec s){s.keys();c.choose("Choose Steward benefit",Arrays.asList(new RulesEngine.Option("cards","+2 Cards"),new RulesEngine.Option("coins","+2 Coins"),new RulesEngine.Option("trash","Trash 2 cards")),1,1,false,ids->{if(ids.get(0).equals("cards"))c.draw(2);else if(ids.get(0).equals("coins"))c.bonus("coins",2);else discard(c,2,false,null);});}
    private static void swindler(RulesEngine.Context c,EffectSpec s){s.keys();c.bonus("coins",2);c.attack(Collections.singletonList(effect("swindlerAttack")));}
    private static void swindlerAttack(RulesEngine.Context c,EffectSpec s){List<RulesEngine.Instance> top=c.inspectTop(1,true);if(top.isEmpty())return;RulesEngine.Instance old=top.get(0);int cost=c.engine().cost(c.actor,old.card());c.move(old,RulesEngine.Zone.DECK,RulesEngine.Zone.TRASH,false);RulesEngine.Context attacker=c.forPlayer(c.event.actor);List<RulesEngine.Option> opts=new ArrayList<>();for(String id:c.engine().supplyIds()){Card card=c.engine().catalog().byId(id);if(c.engine().pile(id)>0&&c.engine().cost(attacker.actor,card)==cost)opts.add(new RulesEngine.Option(id,card.title));}attacker.choose("Choose a replacement card",opts,0,1,false,ids->{if(!ids.isEmpty())attacker.gain(ids.get(0),RulesEngine.Zone.DISCARD,false);});}
    private static void torturer(RulesEngine.Context c,EffectSpec s){s.keys();c.draw(3);c.attack(Collections.singletonList(effect("torturerAttack")));}
    private static void torturerAttack(RulesEngine.Context c,EffectSpec s){c.choose("Choose Torturer response",Arrays.asList(new RulesEngine.Option("discard","Discard 2 cards"),new RulesEngine.Option("curse","Gain a Curse to hand")),1,1,false,ids->{if(ids.get(0).equals("discard"))discard(c,2,false,null);else if(c.engine().pile("curse")>0)c.gain("curse",RulesEngine.Zone.HAND,false);});}
    private static void tradingPost(RulesEngine.Context c,EffectSpec s){s.keys();c.select(RulesEngine.Zone.HAND,any(),2,2,false,cards->{c.moveAll(cards,RulesEngine.Zone.HAND,RulesEngine.Zone.TRASH,false);c.after(()->{if(c.engine().pile("silver")>0)c.gain("silver",RulesEngine.Zone.HAND,false);});});}
    private static void upgrade(RulesEngine.Context c,EffectSpec s){s.keys();c.draw(1);c.bonus("actions",1);c.select(RulesEngine.Zone.HAND,any(),1,1,false,cards->{RulesEngine.Instance old=cards.get(0);int cost=c.engine().cost(c.actor,old.card())+1;c.move(old,RulesEngine.Zone.HAND,RulesEngine.Zone.TRASH,false);gainChoice(c,new RulesEngine.Filter("",cost,cost,""),"discard",false,id->{});});}
    private static void wishingWell(RulesEngine.Context c,EffectSpec s){s.keys();c.draw(1);c.bonus("actions",1);List<RulesEngine.Option> opts=new ArrayList<>();for(String id:c.engine().supplyIds())opts.add(new RulesEngine.Option(id,c.engine().catalog().byId(id).title));c.choose("Name a card",opts,1,1,false,ids->{List<RulesEngine.Instance> top=c.inspectTop(1,false);if(!top.isEmpty()&&top.get(0).card().id.equals(ids.get(0)))c.move(top.get(0),RulesEngine.Zone.DECK,RulesEngine.Zone.HAND,false);});}
    private static void island(RulesEngine.Context c,EffectSpec s){s.keys();List<RulesEngine.Instance> hand=c.engine().zone(c.actor,RulesEngine.Zone.HAND);c.select(RulesEngine.Zone.HAND,any(),hand.isEmpty()?0:1,1,false,cards->{c.move(c.source,RulesEngine.Zone.PLAY,RulesEngine.Zone.ISLAND_MAT,false);if(!cards.isEmpty())c.move(cards.get(0),RulesEngine.Zone.HAND,RulesEngine.Zone.ISLAND_MAT,false);});}
    private static void blockade(RulesEngine.Context c,EffectSpec s){s.keys();List<RulesEngine.Option> opts=new ArrayList<>();for(String id:c.engine().supplyIds()){Card card=c.engine().catalog().byId(id);if(c.engine().pile(id)>0&&c.engine().cost(c.actor,card)<=4)opts.add(new RulesEngine.Option(id,card.title));}c.choose("Gain a card to set aside",opts,1,1,false,ids->c.gainUntil(ids.get(0),RulesEngine.Zone.SET_ASIDE,1,RulesEngine.Zone.HAND,true));}
    private static void haven(RulesEngine.Context c,EffectSpec s){s.keys();c.draw(1);c.bonus("actions",1);if(!c.engine().zone(c.actor,RulesEngine.Zone.HAND).isEmpty())c.select(RulesEngine.Zone.HAND,any(),1,1,false,cards->c.setAsideUntil(cards,RulesEngine.Zone.HAND,1,RulesEngine.Zone.HAND,true));}
    private static void cutpurse(RulesEngine.Context c,EffectSpec s){s.keys();c.bonus("coins",2);c.attack(Collections.singletonList(effect("cutpurseAttack")));}
    private static void cutpurseAttack(RulesEngine.Context c,EffectSpec s){List<RulesEngine.Instance> copper=new ArrayList<>();for(RulesEngine.Instance i:c.engine().zone(c.actor,RulesEngine.Zone.HAND))if(i.card().id.equals("copper"))copper.add(i);if(!copper.isEmpty())c.move(copper.get(0),RulesEngine.Zone.HAND,RulesEngine.Zone.DISCARD,false);}
    private static void monkey(RulesEngine.Context c,EffectSpec s){s.keys();c.delay(1,Collections.singletonList(effect("bonus","cards",1)),true);}
    private static void nativeVillage(RulesEngine.Context c,EffectSpec s){s.keys();c.bonus("actions",2);c.choose("Native Village",Arrays.asList(new RulesEngine.Option("set","Set aside top card"),new RulesEngine.Option("take","Take Native Village mat")),1,1,false,ids->{if(ids.get(0).equals("set")){List<RulesEngine.Instance> top=c.inspectTop(1,false);if(!top.isEmpty())c.move(top.get(0),RulesEngine.Zone.DECK,RulesEngine.Zone.NATIVE_MAT,false);}else{List<RulesEngine.Instance> mat=c.engine().zone(c.actor,RulesEngine.Zone.NATIVE_MAT);c.moveAll(mat,RulesEngine.Zone.NATIVE_MAT,RulesEngine.Zone.HAND,false);}});}
    private static void tactician(RulesEngine.Context c,EffectSpec s){s.keys();int n=c.engine().zone(c.actor,RulesEngine.Zone.HAND).size();if(n==0)return;discard(c,n,false,()->c.delay(1,Arrays.asList(effect("bonus","cards",5,"actions",1,"buys",1)),true));}
    private static void tacticianDiscard(RulesEngine.Context c,EffectSpec s){discard(c,s.positive("count",2),true,null);}
    private static void outpost(RulesEngine.Context c,EffectSpec s){s.keys();if(c.engine().playedActions(c.actor)==1)c.extraTurn(3);}
    private static void sailor(RulesEngine.Context c,EffectSpec s){s.keys();c.bonus("actions",1);c.delay(1,Arrays.asList(effect("bonus","coins",2),effect("durationDiscard","count",1)),true);}
    private static void seaChart(RulesEngine.Context c,EffectSpec s){s.keys();c.draw(1);List<RulesEngine.Instance> top=c.inspectTop(1,false);if(top.isEmpty())return;boolean found=false;for(RulesEngine.Instance i:c.engine().zone(c.actor,RulesEngine.Zone.PLAY))if(i.card().id.equals(top.get(0).card().id))found=true;if(found)c.move(top.get(0),RulesEngine.Zone.DECK,RulesEngine.Zone.HAND,false);}
    private static void treasureMap(RulesEngine.Context c,EffectSpec s){s.keys();c.move(c.source,RulesEngine.Zone.PLAY,RulesEngine.Zone.TRASH,false);List<RulesEngine.Instance> maps=new ArrayList<>();for(RulesEngine.Instance i:c.engine().zone(c.actor,RulesEngine.Zone.HAND))if(i.card().id.equals("treasure-map"))maps.add(i);if(!maps.isEmpty()){c.move(maps.get(0),RulesEngine.Zone.HAND,RulesEngine.Zone.TRASH,false);for(int i=0;i<4&&c.engine().pile("gold")>0;i++)c.gain("gold",RulesEngine.Zone.DECK,false);}}
    private static void salvager(RulesEngine.Context c,EffectSpec s){s.keys();c.bonus("buys",1);c.select(RulesEngine.Zone.HAND,any(),0,1,false,cards->{if(!cards.isEmpty()){RulesEngine.Instance i=cards.get(0);c.move(i,RulesEngine.Zone.HAND,RulesEngine.Zone.TRASH,false);c.bonus("coins",c.engine().cost(c.actor,i.card()));}});}
    private static void smugglers(RulesEngine.Context c,EffectSpec s){s.keys();List<Integer> ids=c.players();int pos=ids.indexOf(c.actor);int right=ids.get((pos-1+ids.size())%ids.size());List<RulesEngine.Option> opts=new ArrayList<>();for(Card card:c.engine().lastTurnGains(right))if(c.engine().pile(card.id)>0&&c.engine().cost(c.actor,card)<=6)opts.add(new RulesEngine.Option(card.id,card.title));c.choose("Gain a card gained last turn",opts,0,1,false,x->{if(!x.isEmpty())c.gain(x.get(0),RulesEngine.Zone.DISCARD,false);});}
    private static void lookout(RulesEngine.Context c,EffectSpec s){s.keys();List<RulesEngine.Instance> top=c.inspectTop(3,false);if(top.isEmpty())return;c.selectCards(top,"Trash one card",1,1,false,trash->{c.move(trash.get(0),RulesEngine.Zone.DECK,RulesEngine.Zone.TRASH,false);List<RulesEngine.Instance> rest=new ArrayList<>(top);rest.removeAll(trash);if(rest.isEmpty())return;c.selectCards(rest,"Discard one card",1,1,false,discard->{c.move(discard.get(0),RulesEngine.Zone.DECK,RulesEngine.Zone.DISCARD,false);rest.remove(discard.get(0));if(!rest.isEmpty())c.move(rest.get(0),RulesEngine.Zone.DECK,RulesEngine.Zone.DECK,false);});});}
    private static void pirate(RulesEngine.Context c,EffectSpec s){s.keys();c.delay(1,Collections.singletonList(effect("gainTreasure")),true);}
    private static void pirateReaction(RulesEngine.Context c,EffectSpec s){s.keys();if(c.event!=null&&c.event.card!=null&&c.event.card.card().types.contains("treasure"))c.play(c.source,RulesEngine.Zone.HAND,1);}
    private static void sailorReaction(RulesEngine.Context c,EffectSpec s){s.keys();if(c.event==null||c.event.target!=c.actor)return;int turn=c.engine().turnCount(c.actor);if(c.engine().token(c.actor,"sailorTurn")==turn)return;if(c.event.card!=null&&c.event.card.card().types.contains("duration")){c.token("sailorTurn",turn-c.engine().token(c.actor,"sailorTurn"));c.play(c.source,RulesEngine.Zone.PLAY,1);}}
    private static void corsairReaction(RulesEngine.Context c,EffectSpec s){s.keys();if(c.event==null||c.event.card==null||c.event.target==c.actor)return;if(!c.event.card.card().id.equals("silver")&&!c.event.card.card().id.equals("gold"))return;String key="corsair:"+c.source.id()+":"+c.event.target;int turn=c.engine().turnCount(c.event.target);if(c.engine().token(c.actor,key)==turn)return;c.token(key,turn-c.engine().token(c.actor,key));c.forPlayer(c.event.target).move(c.event.card,RulesEngine.Zone.PLAY,RulesEngine.Zone.TRASH,false);}
    private static void monkeyReaction(RulesEngine.Context c,EffectSpec s){s.keys();if(c.event==null||c.event.target==c.actor)return;List<Integer> ids=c.players();int pos=ids.indexOf(c.actor);int right=ids.get((pos-1+ids.size())%ids.size());if(c.event.target==right)c.draw(1);}
    private static void gainTreasure(RulesEngine.Context c,EffectSpec s){List<RulesEngine.Option> opts=new ArrayList<>();for(String id:c.engine().supplyIds()){Card card=c.engine().catalog().byId(id);if(c.engine().pile(id)>0&&card.types.contains("treasure")&&c.engine().cost(c.actor,card)<=6)opts.add(new RulesEngine.Option(id,card.title));}c.choose("Gain a Treasure",opts,0,1,false,ids->{if(!ids.isEmpty())c.gain(ids.get(0),RulesEngine.Zone.HAND,false);});}
    private static void durationDiscard(RulesEngine.Context c,EffectSpec s){discard(c,s.positive("count",2),true,null);}
    private static void treasuryEnd(RulesEngine.Context c,EffectSpec s){
        s.keys();if(c.boughtVictory())return;
        c.choose("Put Treasury on your deck?",YES_NO,1,1,false,ids->{
            if(ids.get(0).equals("yes")&&c.source!=null)c.move(c.source,RulesEngine.Zone.PLAY,RulesEngine.Zone.DECK,false);
        });
    }
}
