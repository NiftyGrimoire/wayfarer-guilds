package com.wayfarer.guilds.net;
import com.wayfarer.guilds.core.*;
import java.io.*;
import java.util.*;

/** Small explicit binary protocol, no Java object deserialization. */
public final class Wire {
    public static final String VERSION="WAYFARER/2", SERVICE="_wayfarer._tcp.";
    public static final int DEFAULT_PORT=47281;
    private Wire() {}
    static void state(DataOutputStream out,Game.View v) throws IOException {
        out.writeUTF("STATE");
        out.writeLong(v.revision()); out.writeUTF(v.phase().name());
        out.writeInt(v.you()); out.writeInt(v.turn()); out.writeInt(v.round()); out.writeInt(v.supplies()); out.writeInt(v.insight());
        out.writeInt(v.players().size());
        for(Game.PlayerView p:v.players()) {
            out.writeInt(p.id()); out.writeUTF(p.name()); out.writeInt(p.renown());
            out.writeInt(p.deck()); out.writeInt(p.discard()); out.writeInt(p.hand()); out.writeBoolean(p.host());
        }
        cards(out,v.hand()); cards(out,v.market()); cards(out,v.played()); out.writeUTF(v.message()); out.flush();
    }
    static Game.View readState(DataInputStream in,CardCatalog catalog) throws IOException {
        long revision=in.readLong(); Game.Phase phase=Game.Phase.valueOf(in.readUTF());
        int you=in.readInt(), turn=in.readInt(), round=in.readInt(), supplies=in.readInt(), insight=in.readInt();
        int n=count(in,Game.MAX_PLAYERS);
        ArrayList<Game.PlayerView> players=new ArrayList<>();
        for(int i=0;i<n;i++) players.add(new Game.PlayerView(in.readInt(),in.readUTF(),in.readInt(),in.readInt(),in.readInt(),in.readInt(),in.readBoolean()));
        List<Card> hand=cards(in,catalog),market=cards(in,catalog),played=cards(in,catalog);
        return new Game.View(revision,phase,you,turn,round,supplies,insight,players,hand,market,played,in.readUTF());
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
