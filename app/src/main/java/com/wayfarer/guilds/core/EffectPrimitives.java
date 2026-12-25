package com.wayfarer.guilds.core;

import java.util.*;

/** Parameterized effect handlers. More specialized cards can register Java handlers over Context. */
public final class EffectPrimitives {
    private EffectPrimitives(){}
    public record Bonus(int supplies,int insight,int cards,int renown,int coins,int actions,int buys) {
        public static Bonus parse(EffectSpec spec){
            spec.keys("supplies","insight","cards","renown","coins","actions","buys");
            return new Bonus(spec.number("supplies",0),spec.number("insight",0),spec.positive("cards",0),
                    spec.number("renown",0),spec.number("coins",0),spec.number("actions",0),spec.number("buys",0));
        }
        void apply(RulesEngine.Context c){
            c.draw(cards);apply(c,"supplies",supplies);apply(c,"insight",insight);apply(c,"renown",renown);
            apply(c,"coins",coins);apply(c,"actions",actions);apply(c,"buys",buys);
        }
        private static void apply(RulesEngine.Context c,String key,int amount){if(amount!=0)c.bonus(key,amount);}
    }
    public static RulesEngine.Zone zone(String name){
        switch(name){
            case "hand":return RulesEngine.Zone.HAND;case "deck":case "deckTop":case "deckBottom":return RulesEngine.Zone.DECK;
            case "discard":return RulesEngine.Zone.DISCARD;case "play":return RulesEngine.Zone.PLAY;
            case "setAside":return RulesEngine.Zone.SET_ASIDE;case "trash":return RulesEngine.Zone.TRASH;
            default:throw new IllegalArgumentException("Unknown zone "+name);
        }
    }
    private static RulesEngine.Filter filter(EffectSpec s){
        return new RulesEngine.Filter(s.text("type",""),s.positive("minCost",0),s.positive("maxCost",10000),s.text("notId",""));
    }
    private static EffectSpec effect(String name,Map<String,Object> parameters){return new EffectSpec(name,parameters);}
    private static EffectSpec bonusSpec(Object value){
        return effect("bonus",Json.object(value,"bonus"));
    }
    private static void gainChoice(RulesEngine.Context c,RulesEngine.Filter filter,String destination,boolean optional){
        List<RulesEngine.Option> options=new ArrayList<>();
        for(String id:c.eligiblePiles(filter))options.add(new RulesEngine.Option(id,c.engine().catalog().byId(id).title+" ("+c.engine().cost(c.actor,c.engine().catalog().byId(id))+")"));
        c.choose("Gain a card",options,optional?0:1,1,false,ids->{if(!ids.isEmpty())c.gain(ids.get(0),zone(destination),destination.equals("deckBottom"));});
    }
    static void install(RulesEngine engine){
        engine.register("bonus",(c,s)->Bonus.parse(s).apply(c));
        engine.register("draw",(c,s)->{s.keys("count");c.draw(s.positive("count",1));});
        engine.register("move",(c,s)->{
            s.keys("from","to","count","optional","type","minCost","maxCost","notId","look");
            RulesEngine.Zone from=zone(s.text("from","hand"));String destination=s.text("to","discard");RulesEngine.Zone to=zone(destination);
            int count=s.positive("count",1);boolean optional=s.flag("optional",false);
            if(from==RulesEngine.Zone.DECK){
                List<RulesEngine.Instance> visible=c.inspectTop(s.positive("look",count),false);
                List<RulesEngine.Instance> matching=new ArrayList<>();
                for(RulesEngine.Instance card:visible)if(filter(s).accepts(card.card(),c.engine().cost(c.actor,card.card())))matching.add(card);
                c.selectCards(matching,"Choose inspected cards",optional?0:count,count,true,cards->c.moveAll(cards,from,to,destination.equals("deckBottom")));
            }else if(to==RulesEngine.Zone.TRASH)c.selectCards(c.matching(from,filter(s)),
                    "Choose cards to trash from "+from.name().toLowerCase(Locale.ROOT),optional?0:count,count,false,
                    cards->c.moveAll(cards,from,to,false));
            else c.select(from,filter(s),optional?0:count,count,to==RulesEngine.Zone.DECK,
                    cards->c.moveAll(cards,from,to,destination.equals("deckBottom")));
        });
        engine.register("moveSelf",(c,s)->{
            s.keys("from","to");RulesEngine.Zone from=zone(s.text("from","play"));String dest=s.text("to","discard");
            if(c.source!=null&&c.engine().zone(c.actor,from).contains(c.source))c.move(c.source,from,zone(dest),dest.equals("deckBottom"));
        });
        engine.register("gain",(c,s)->{
            s.keys("type","minCost","maxCost","notId","destination","optional","id");
            String destination=s.text("destination","discard"),id=s.text("id","");
            if(!id.isEmpty()){if(c.eligiblePiles(filter(s)).contains(id))c.gain(id,zone(destination),destination.equals("deckBottom"));}
            else gainChoice(c,filter(s),destination,s.flag("optional",false));
        });
        engine.register("inspect",(c,s)->{s.keys("count","public");c.inspectTop(s.positive("count",1),s.flag("public",false));});
        engine.register("reveal",(c,s)->{
            s.keys("from","count","type","minCost","maxCost","notId","optional");
            RulesEngine.Zone from=zone(s.text("from","hand"));int n=s.positive("count",1);
            if(from==RulesEngine.Zone.DECK)c.inspectTop(n,true);
            else c.select(from,filter(s),s.flag("optional",false)?0:n,n,false,cards->c.reveal(cards,true));
        });
        engine.register("revealUntil",(c,s)->{
            s.keys("type","minCost","maxCost","notId","matches","limit","public","matchTo","otherTo");
            String match=s.text("matchTo","hand"),other=s.text("otherTo","discard");
            c.revealUntil(filter(s),s.positive("matches",1),s.positive("limit",256),s.flag("public",true),
                    cards->c.moveAll(cards,RulesEngine.Zone.SET_ASIDE,zone(match),match.equals("deckBottom")),
                    cards->c.moveAll(cards,RulesEngine.Zone.SET_ASIDE,zone(other),other.equals("deckBottom")));
        });
        engine.register("setAsideUntil",(c,s)->{
            s.keys("from","type","minCost","maxCost","notId","count","optional","turns","destination","hold");
            RulesEngine.Zone from=zone(s.text("from","hand"));int n=s.positive("count",1);
            c.select(from,filter(s),s.flag("optional",false)?0:n,n,false,cards->{if(!cards.isEmpty())c.setAsideUntil(cards,from,s.positive("turns",1),zone(s.text("destination","hand")),s.flag("hold",true));});
        });
        engine.register("reorder",(c,s)->{
            s.keys("count","public","to");List<RulesEngine.Instance> cards=c.inspectTop(s.positive("count",1),s.flag("public",false));
            String destination=s.text("to","deckTop");
            c.selectCards(cards,"Order inspected cards (first is uppermost)",cards.size(),cards.size(),true,
                    selected->c.moveAll(selected,RulesEngine.Zone.DECK,zone(destination),destination.equals("deckBottom")));
        });
        engine.register("inspectAndReorder",(c,s)->{
            s.keys("look","maxDiscard");List<RulesEngine.Instance> cards=c.inspectTop(s.positive("look",1),false);
            c.selectCards(cards,"Discard inspected cards",0,s.positive("maxDiscard",0),false,discard->{
                List<RulesEngine.Instance> keep=new ArrayList<>(cards);keep.removeAll(discard);
                // Discard events run before the reorder prompt.
                c.after(()->c.selectCards(keep,"Order remaining cards (first is uppermost)",keep.size(),keep.size(),true,
                        ordered->c.moveAll(ordered,RulesEngine.Zone.DECK,RulesEngine.Zone.DECK,false)));
                c.moveAll(discard,RulesEngine.Zone.DECK,RulesEngine.Zone.DISCARD,false);
            });
        });
        engine.register("playAgain",(c,s)->{
            s.keys("from","times","optional","type","minCost","maxCost","notId");
            RulesEngine.Zone from=zone(s.text("from","hand"));int times=s.positive("times",2);
            if(from==RulesEngine.Zone.DECK){List<RulesEngine.Instance> visible=new ArrayList<>();for(RulesEngine.Instance card:c.inspectTop(1,false))if(filter(s).accepts(card.card(),c.engine().cost(c.actor,card.card())))visible.add(card);
                c.selectCards(visible,"Play inspected card",s.flag("optional",false)?0:1,1,false,cards->{if(!cards.isEmpty())c.play(cards.get(0),from,times);});
            }else c.select(from,filter(s),s.flag("optional",false)?0:1,1,false,cards->{if(!cards.isEmpty())c.play(cards.get(0),from,times);});
        });
        engine.register("returnToSupply",(c,s)->{
            s.keys("from","type","minCost","maxCost","notId","optional");RulesEngine.Zone from=zone(s.text("from","hand"));
            c.select(from,filter(s),s.flag("optional",false)?0:1,1,false,cards->{if(!cards.isEmpty())c.returnToSupply(cards.get(0),from);});
        });
        engine.register("gainFromTrash",(c,s)->{
            s.keys("type","minCost","maxCost","notId","destination","optional");
            c.select(RulesEngine.Zone.TRASH,filter(s),s.flag("optional",false)?0:1,1,false,cards->{if(!cards.isEmpty())c.gainFromTrash(cards.get(0),zone(s.text("destination","discard")));});
        });
        engine.register("repeat",(c,s)->{
            s.keys("times","effects");int times=s.positive("times",1);if(times>10)throw new IllegalArgumentException("Repeat limit");
            List<EffectSpec> block=new ArrayList<>();for(int i=0;i<times;i++)block.addAll(s.effects("effects"));c.effects(block);
        });
        engine.register("attack",(c,s)->{s.keys("effects");c.attack(s.effects("effects"));});
        engine.register("eachPlayer",(c,s)->{s.keys("includeSelf","effects");c.eachPlayer(s.flag("includeSelf",true),s.effects("effects"));});
        engine.register("cancelAttack",(c,s)->{s.keys();c.cancelAttack();});
        engine.register("delay",(c,s)->{s.keys("turns","hold","effects");c.delay(s.positive("turns",1),s.effects("effects"),s.flag("hold",true));});
        engine.register("modifyCost",(c,s)->{s.keys("type","delta","allPlayers");c.modifyCost(s.text("type",""),s.number("delta",0),s.flag("allPlayers",true));});
        engine.register("extraTurn",(c,s)->{s.keys("handSize");c.extraTurn(s.positive("handSize",5));});
        engine.register("token",(c,s)->{s.keys("name","amount");c.token(s.text("name","vp"),s.number("amount",1));});
        engine.register("pileToken",(c,s)->{
            s.keys("id","name","amount");String id=s.text("id",c.event!=null&&c.event.card!=null?c.event.card.card().id:c.source!=null?c.source.card().id:"");
            c.pileToken(id,s.text("name","marker"),s.number("amount",1));
        });
        engine.register("spendToken",(c,s)->{
            s.keys("name","max","resource","per");String name=s.text("name","coin");int max=Math.min(c.engine().token(c.actor,name),s.positive("max",1000));
            List<RulesEngine.Option> options=new ArrayList<>();for(int i=0;i<=max;i++)options.add(new RulesEngine.Option(Integer.toString(i),Integer.toString(i)));
            c.choose("Spend "+name+" tokens",options,1,1,false,chosen->{int n=Integer.parseInt(chosen.get(0));c.token(name,-n);c.bonus(s.text("resource","coins"),Math.multiplyExact(n,s.number("per",1)));});
        });
        engine.register("discardForBonus",(c,s)->{
            s.keys("type","optional","reward");c.select(RulesEngine.Zone.HAND,filter(s),s.flag("optional",true)?0:1,1,false,cards->{
                if(!cards.isEmpty()){c.effects(Collections.singletonList(bonusSpec(s.parameters().get("reward"))));c.move(cards.get(0),RulesEngine.Zone.HAND,RulesEngine.Zone.DISCARD,false);}
            });
        });
        engine.register("trashForGain",(c,s)->{
            s.keys("type","gainType","costIncrease","exactCost","optional","destination");
            c.select(RulesEngine.Zone.HAND,filter(s),s.flag("optional",false)?0:1,1,false,cards->{
                if(cards.isEmpty())return;RulesEngine.Instance card=cards.get(0);
                int price=Math.max(0,c.engine().cost(c.actor,card.card())+s.number("costIncrease",0));
                c.after(()->gainChoice(c,new RulesEngine.Filter(s.text("gainType",""),s.flag("exactCost",false)?price:0,price,""),s.text("destination","discard"),false));
                c.move(card,RulesEngine.Zone.HAND,RulesEngine.Zone.TRASH,false);
            });
        });
        engine.register("countBonus",(c,s)->{
            s.keys("zone","type","minCost","maxCost","notId","resource","per","distinct","divisor");
            List<RulesEngine.Instance> cards=s.text("zone","play").equals("owned")?c.engine().owned(c.actor):c.matching(zone(s.text("zone","play")),filter(s));
            Set<String> distinct=new HashSet<>();int n=0;
            for(RulesEngine.Instance card:cards)if(filter(s).accepts(card.card(),c.engine().cost(c.actor,card.card()))){n++;distinct.add(card.card().id);}
            int divisor=s.positive("divisor",1);if(divisor==0)throw new IllegalArgumentException("divisor must be positive");
            int amount=Math.multiplyExact((s.flag("distinct",false)?distinct.size():n)/divisor,s.number("per",1));
            if(s.text("resource","coins").equals("cards"))c.draw(amount);else c.bonus(s.text("resource","coins"),amount);
        });
        engine.register("typeThresholdBonus",(c,s)->{
            s.keys("zone","type","count","met","unmet");boolean met=c.count(zone(s.text("zone","hand")),filter(s))>=s.positive("count",1);
            Object chosen=s.parameters().get(met?"met":"unmet");if(chosen!=null)Bonus.parse(bonusSpec(chosen)).apply(c);
        });
        engine.register("choose",(c,s)->{
            s.keys("options","min","max");List<Object> raw=Json.array(s.parameters().get("options"),"options");
            List<RulesEngine.Option> options=new ArrayList<>();List<List<EffectSpec>> effects=new ArrayList<>();
            for(int i=0;i<raw.size();i++){
                Map<String,Object> m=Json.object(raw.get(i),"option");Json.keys(m,"label","effects");
                options.add(new RulesEngine.Option(Integer.toString(i),Json.string(m.get("label"),"label")));
                List<EffectSpec> block=new ArrayList<>();for(Object spec:Json.array(m.get("effects"),"effects"))block.add(EffectSpec.from(spec));effects.add(block);
            }
            c.choose("Choose benefits",options,s.positive("min",1),s.positive("max",1),true,chosen->{
                List<EffectSpec> selected=new ArrayList<>();for(String id:chosen)selected.addAll(effects.get(Integer.parseInt(id)));c.effects(selected);
            });
        });
        engine.registerScore("fixed",(e,p,c,s)->{s.keys("points");return s.number("points",0);});
        engine.registerScore("pointsPerOwned",(e,p,c,s)->scoreOwned(e,p,s,false));
        engine.registerScore("pointsPerDistinctName",(e,p,c,s)->scoreOwned(e,p,s,true));
        engine.registerScore("pointsPerToken",(e,p,c,s)->{
            s.keys("name","points","base");return Math.addExact(s.number("base",0),Math.multiplyExact(s.number("points",1),e.token(p,s.text("name","vp"))));
        });
    }
    private static int scoreOwned(RulesEngine e,int p,EffectSpec s,boolean distinct){
        s.keys("type","per","points","base","minCost","maxCost","notId");Set<String> ids=new HashSet<>();int n=0;
        for(RulesEngine.Instance card:e.owned(p))if(filter(s).accepts(card.card(),e.cost(p,card.card()))){n++;ids.add(card.card().id);}
        int per=s.positive("per",1);if(per==0)throw new IllegalArgumentException("per must be positive");
        return Math.addExact(s.number("base",0),Math.multiplyExact(s.number("points",1),(distinct?ids.size():n)/per));
    }
}
