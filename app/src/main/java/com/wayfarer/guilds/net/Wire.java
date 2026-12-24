package com.wayfarer.guilds.net;
import com.wayfarer.guilds.core.*;
import java.io.*;
import java.util.*;

/** Bounded binary protocol. Every view is prepared for its specific recipient. */
public final class Wire {
    public static final String VERSION="WAYFARER/4", SERVICE="_wayfarer._tcp.";
    public static final int DEFAULT_PORT=47281;
    private Wire(){}
    static void state(DataOutputStream out,Game.View v)throws IOException{
        out.writeUTF("STATE");out.writeLong(v.revision());out.writeUTF(v.phase().name());
        out.writeInt(v.you());out.writeInt(v.turn());out.writeInt(v.round());out.writeInt(v.coins());
        out.writeInt(v.insight());out.writeInt(v.actions());out.writeInt(v.buys());
        out.writeInt(v.players().size());
        for(Game.PlayerView p:v.players()){
            out.writeInt(p.id());out.writeUTF(p.name());out.writeInt(p.renown());out.writeInt(p.score());out.writeBoolean(p.scoreVisible());
            out.writeInt(p.deck());out.writeInt(p.discard());out.writeInt(p.hand());out.writeBoolean(p.host());
        }
        cards(out,v.hand());piles(out,v.basics());piles(out,v.market());cards(out,v.played());out.writeInt(v.choosing());
        RulesEngine.Choice c=v.choice();out.writeBoolean(c!=null);
        if(c!=null){
            out.writeLong(c.id());out.writeInt(c.player());out.writeUTF(c.prompt());
            out.writeInt(c.min());out.writeInt(c.max());out.writeBoolean(c.ordered());out.writeInt(c.options().size());
            for(RulesEngine.Option o:c.options()){out.writeUTF(o.id());out.writeUTF(o.label());}
        }
        cards(out,v.revealed());out.writeUTF(v.message());out.flush();
    }
    static Game.View readState(DataInputStream in,CardCatalog catalog)throws IOException{
        long revision=in.readLong();Game.Phase phase=Game.Phase.valueOf(in.readUTF());
        int you=in.readInt(),turn=in.readInt(),round=in.readInt(),coins=in.readInt(),insight=in.readInt(),actions=in.readInt(),buys=in.readInt();
        int n=count(in,Game.MAX_PLAYERS);ArrayList<Game.PlayerView> players=new ArrayList<>();
        for(int i=0;i<n;i++)players.add(new Game.PlayerView(in.readInt(),in.readUTF(),in.readInt(),in.readInt(),in.readBoolean(),in.readInt(),in.readInt(),in.readInt(),in.readBoolean()));
        List<Card> hand=cards(in,catalog);List<Game.Pile> basics=piles(in,catalog),market=piles(in,catalog);
        List<Card> played=cards(in,catalog);int choosing=in.readInt();RulesEngine.Choice choice=null;
        if(in.readBoolean()){
            long id=in.readLong();int owner=in.readInt();String prompt=in.readUTF();int min=count(in,256),max=count(in,256);
            boolean ordered=in.readBoolean();int options=count(in,256);ArrayList<RulesEngine.Option> list=new ArrayList<>();
            for(int i=0;i<options;i++)list.add(new RulesEngine.Option(in.readUTF(),in.readUTF()));
            if(owner!=you||owner!=choosing||min>max||max>options)throw new IOException("Invalid choice.");
            choice=new RulesEngine.Choice(id,owner,prompt,list,min,max,ordered);
        }
        return new Game.View(revision,phase,you,turn,round,coins,insight,actions,buys,players,hand,basics,market,played,choosing,choice,cards(in,catalog),in.readUTF());
    }
    private static void cards(DataOutputStream out,List<Card> cards)throws IOException{
        out.writeInt(cards.size());for(Card c:cards)out.writeUTF(c.id);
    }
    private static List<Card> cards(DataInputStream in,CardCatalog catalog)throws IOException{
        int n=count(in,256);ArrayList<Card> list=new ArrayList<>();for(int i=0;i<n;i++)list.add(catalog.byId(in.readUTF()));return list;
    }
    private static void piles(DataOutputStream out,List<Game.Pile> piles)throws IOException{
        out.writeInt(piles.size());for(Game.Pile p:piles){out.writeUTF(p.card().id);out.writeInt(p.cost());out.writeInt(p.copies());}
    }
    private static List<Game.Pile> piles(DataInputStream in,CardCatalog catalog)throws IOException{
        int n=count(in,128);ArrayList<Game.Pile> list=new ArrayList<>();
        for(int i=0;i<n;i++)list.add(new Game.Pile(catalog.byId(in.readUTF()),count(in,100000),count(in,256)));
        return list;
    }
    static List<String> selections(DataInputStream in)throws IOException{
        int n=count(in,256);List<String> selected=new ArrayList<>();for(int i=0;i<n;i++)selected.add(in.readUTF());return selected;
    }
    private static int count(DataInputStream in,int limit)throws IOException{
        int n=in.readInt();if(n<0||n>limit)throw new IOException("Invalid message.");return n;
    }
    static void error(DataOutputStream out,String reason)throws IOException{
        out.writeUTF("ERROR");out.writeUTF(reason);out.flush();
    }
}
