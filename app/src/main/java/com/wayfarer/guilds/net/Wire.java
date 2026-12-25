package com.wayfarer.guilds.net;
import com.wayfarer.guilds.core.*;
import java.io.*;
import java.util.*;

/** Small explicit binary protocol, no Java object deserialization. */
public final class Wire {
    public static final String VERSION="WAYFARER/3", SERVICE="_wayfarer._tcp.";
    public static final int DEFAULT_PORT=47281, MAX_CHOICES=128;
    private Wire() {}
    static void state(DataOutputStream out,Game.View v) throws IOException {
        out.writeUTF("STATE");
        out.writeLong(v.revision()); out.writeUTF(v.phase().name());
        out.writeInt(v.you()); out.writeInt(v.turn()); out.writeInt(v.round());
        out.writeInt(v.coins()); out.writeInt(v.actions()); out.writeInt(v.buys());
        out.writeUTF(v.turnPhase().name()); out.writeBoolean(v.bought()); out.writeBoolean(v.busy());
        out.writeInt(v.players().size());
        for(Game.PlayerView p:v.players()) {
            out.writeInt(p.id()); out.writeUTF(p.name()); out.writeInt(p.victoryPoints());
            out.writeInt(p.deck()); out.writeInt(p.discard()); out.writeInt(p.hand()); out.writeBoolean(p.host());
        }
        cards(out,v.hand());
        out.writeInt(v.market().size());
        for(Game.Pile pile:v.market()) { out.writeUTF(pile.card().id); out.writeInt(pile.remaining()); }
        cards(out,v.played());
        out.writeUTF(v.message());
        Game.ChoiceView choice=v.choice();
        out.writeBoolean(choice!=null);
        if(choice!=null) {
            out.writeLong(choice.id()); out.writeUTF(choice.prompt());
            out.writeInt(choice.options().size());
            for(Game.ChoiceOption option:choice.options()) { out.writeUTF(option.id()); out.writeUTF(option.label()); }
            out.writeInt(choice.min()); out.writeInt(choice.max()); out.writeBoolean(choice.ordered());
        }
        out.flush();
    }
    static Game.View readState(DataInputStream in,CardCatalog catalog) throws IOException {
        long revision=in.readLong(); Game.Phase phase=Game.Phase.valueOf(in.readUTF());
        int you=in.readInt(), turn=in.readInt(), round=in.readInt();
        int coins=in.readInt(), actions=in.readInt(), buys=in.readInt();
        Game.TurnPhase turnPhase=Game.TurnPhase.valueOf(in.readUTF());
        boolean bought=in.readBoolean(), busy=in.readBoolean();
        int n=count(in,Game.MAX_PLAYERS);
        ArrayList<Game.PlayerView> players=new ArrayList<>();
        for(int i=0;i<n;i++) players.add(new Game.PlayerView(in.readInt(),in.readUTF(),in.readInt(),
                in.readInt(),in.readInt(),in.readInt(),in.readBoolean()));
        List<Card> hand=cards(in,catalog);
        int pileCount=count(in,64); ArrayList<Game.Pile> market=new ArrayList<>();
        for(int i=0;i<pileCount;i++) {
            Card card=catalog.byId(in.readUTF()); int remaining=in.readInt();
            if(remaining<0||remaining>256) throw new IOException("Invalid pile count.");
            market.add(new Game.Pile(card,remaining));
        }
        List<Card> played=cards(in,catalog);
        String message=in.readUTF();
        Game.ChoiceView choice=null;
        if(in.readBoolean()) {
            long id=in.readLong(); String prompt=in.readUTF();
            int optionCount=count(in,MAX_CHOICES); ArrayList<Game.ChoiceOption> options=new ArrayList<>();
            for(int i=0;i<optionCount;i++) options.add(new Game.ChoiceOption(in.readUTF(),in.readUTF()));
            int min=in.readInt(), max=in.readInt(); boolean ordered=in.readBoolean();
            if(min<0||max<min||max>optionCount) throw new IOException("Invalid choice bounds.");
            choice=new Game.ChoiceView(id,prompt,options,min,max,ordered);
        }
        return new Game.View(revision,phase,you,turn,round,coins,actions,buys,turnPhase,bought,busy,
                players,hand,market,played,message,choice);
    }
    private static void cards(DataOutputStream out,List<Card> cards) throws IOException {
        out.writeInt(cards.size()); for(Card c:cards) out.writeUTF(c.id);
    }
    private static List<Card> cards(DataInputStream in,CardCatalog catalog) throws IOException {
        int n=count(in,256); ArrayList<Card> cards=new ArrayList<>();
        for(int i=0;i<n;i++) cards.add(catalog.byId(in.readUTF()));
        return cards;
    }
    private static int count(DataInputStream in,int limit) throws IOException {
        int n=in.readInt(); if(n<0||n>limit) throw new IOException("Invalid message."); return n;
    }
    static void error(DataOutputStream out,String reason) throws IOException {
        out.writeUTF("ERROR"); out.writeUTF(reason); out.flush();
    }
}
