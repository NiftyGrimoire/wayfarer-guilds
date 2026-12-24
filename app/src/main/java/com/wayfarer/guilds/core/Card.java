package com.wayfarer.guilds.core;

/** Original card catalog: all effects resolve immediately when played. */
public enum Card {
    PACK("Provision Pack", 0, 1,0,0,0, "1 supply"),
    NOTE("Trail Journal", 0, 0,1,0,0, "1 insight"),
    SCOUT("Ridge Scout", 0, 0,0,1,0, "Draw 1"),
    FORAGER("Forager", 2, 2,0,0,0, "2 supplies"),
    CARTOGRAPHER("Cartographer", 3, 0,2,1,0, "2 insight · draw 1"),
    TRADER("Caravan Trader", 4, 3,0,0,0, "3 supplies"),
    ARCHIVIST("Archive Keeper", 4, 0,3,0,0, "3 insight"),
    ENVOY("Frontier Envoy", 5, 1,1,0,2, "1 supply · 1 insight · 2 renown"),
    GUIDE("Mountain Guide", 5, 1,0,2,0, "1 supply · draw 2"),
    CHRONICLER("Guild Chronicler", 6, 0,2,0,3, "2 insight · 3 renown");

    public final String title, effect;
    public final int cost, supplies, insight, draw, renown;
    Card(String title,int cost,int supplies,int insight,int draw,int renown,String effect) {
        this.title=title; this.cost=cost; this.supplies=supplies; this.insight=insight;
        this.draw=draw; this.renown=renown; this.effect=effect;
    }
    public boolean isMarket() { return cost > 0; }
}
