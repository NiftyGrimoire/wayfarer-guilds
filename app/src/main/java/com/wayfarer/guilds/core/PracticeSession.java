package com.wayfarer.guilds.core;

import java.util.Collections;
import java.util.List;
import java.util.Random;

/** In-process, one-seat session. No sockets, discovery, or Android dependencies. */
public final class PracticeSession {
    private final Game game;
    private final int player;
    public PracticeSession(CardCatalog catalog,String name){this(catalog,name,new Random());}
    public PracticeSession(CardCatalog catalog,String name,Random random){
        game=new Game(catalog,random,true);
        player=game.join(name,true);
        game.start(player);
    }
    public Game.View view(){return game.view(player);}
    public Game.View action(String command,long revision,int index){
        game.command(player,command,revision,index,0,Collections.emptyList());
        return view();
    }
    public Game.View choose(long revision,long choiceId,List<String> selected){
        game.command(player,"CHOOSE",revision,0,choiceId,selected);
        return view();
    }
}
