package com.wayfarer.guilds.core;
import java.util.*;

/** Immutable definition. Physical cards are separate instances in the advanced rules engine. */
public final class Card {
    public final String id,title,effect;
    public final int cost,starterCopies,marketCopies;
    public final Set<String> types;
    public final List<EffectSpec> onPlay;
    public final List<Trigger> triggers;
    public final EffectSpec score;
    public record Trigger(String event,String timing,String zone,String scope,boolean optional,List<EffectSpec> effects) {
        public Trigger { effects=Collections.unmodifiableList(new ArrayList<>(effects)); }
    }
    Card(String id,String title,int cost,int starterCopies,int marketCopies,Set<String> types,
         String effect,List<EffectSpec> onPlay,List<Trigger> triggers,EffectSpec score) {
        this.id=id;this.title=title;this.cost=cost;this.starterCopies=starterCopies;this.marketCopies=marketCopies;
        this.types=Collections.unmodifiableSet(new LinkedHashSet<>(types));this.effect=effect;
        this.onPlay=Collections.unmodifiableList(new ArrayList<>(onPlay));
        this.triggers=Collections.unmodifiableList(new ArrayList<>(triggers));this.score=score;
    }
    public boolean isMarket(){return marketCopies>0;}
    @Override public String toString(){return title;}
}
