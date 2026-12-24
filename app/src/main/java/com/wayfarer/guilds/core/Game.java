package com.wayfarer.guilds.core;
import java.util.*;

/** Authoritative game state. The server serializes access to this object. */
public final class Game {
    public static final int MIN_PLAYERS=2, MAX_PLAYERS=4, MAX_ROUNDS=10, TARGET_RENOWN=25, MARKET_SIZE=5;
    public enum Phase { LOBBY, PLAYING, FINISHED, ABORTED }
    public record PlayerView(int id,String name,int renown,int deck,int discard,int hand,boolean host) {}
    public record View(long revision, Phase phase, int you, int turn, int round, int supplies, int insight,
                       List<PlayerView> players, List<Card> hand, List<Card> market,
                       List<Card> played, String message) {}
    private static final class Player {
        final int id; final String name; final boolean host;
        final ArrayList<Card> deck=new ArrayList<>(), discard=new ArrayList<>(), hand=new ArrayList<>();
        int renown;
        Player(int id,String name,boolean host) { this.id=id; this.name=name; this.host=host; }
    }
    private final Random rng;
    private final CardCatalog catalog;
    private final ArrayList<Player> players=new ArrayList<>();
    private final ArrayList<Card> marketDeck=new ArrayList<>(), market=new ArrayList<>(), played=new ArrayList<>();
    private Phase phase=Phase.LOBBY;
    private long revision=0;
    private int nextId=1, current=0, round=1, supplies=0, insight=0;
    private String message="Waiting for the expedition.";
    public Game(CardCatalog catalog) { this(catalog,new Random()); }
    public Game(CardCatalog catalog,Random rng) {
        this.catalog=Objects.requireNonNull(catalog); this.rng=rng;
        // The existing rotating-market ruleset currently supports immediate bonuses only.
        // Advanced catalogs use RulesEngine and its resumable choice protocol.
        for(Card card:catalog.cards()) {
            if(!card.triggers.isEmpty()||card.score!=null)throw new IllegalArgumentException("Advanced card cannot be used in the original ruleset: "+card.id);
            for(EffectSpec spec:card.onPlay) {
                if(!spec.effect().equals("bonus"))throw new IllegalArgumentException("Unsupported original-ruleset effect: "+spec.effect());
                EffectPrimitives.Bonus grant=EffectPrimitives.Bonus.parse(spec);
                if(grant.supplies()<0||grant.insight()<0||grant.renown()<0||grant.coins()!=0||grant.actions()!=0||grant.buys()!=0)throw new IllegalArgumentException("Invalid original-ruleset bonus");
            }
        }
    }
    public Phase phase() { return phase; }

    public int join(String name,boolean host) {
        demand(phase==Phase.LOBBY,"This expedition has already started.");
        demand(players.size()<MAX_PLAYERS,"Room is full.");
        demand(host ? players.isEmpty() : !players.isEmpty(),"Wait for the host to connect.");
        name=name.trim();
        demand(!name.isEmpty()&&name.length()<=24,"Choose a name of 1-24 characters.");
        int id=nextId++;
        players.add(new Player(id,name,host));
        message=name+" joined."; revision++;
        return id;
    }
    public void disconnect(int id) {
        Player p=player(id);
        if(phase==Phase.LOBBY && !p.host) {
            players.remove(p); message=p.name+" left."; revision++;
        } else if(phase==Phase.LOBBY || phase==Phase.PLAYING) {
            phase=Phase.ABORTED; message=p.name+" disconnected. This expedition has ended."; revision++;
        }
    }
    public void start(int id) {
        demand(phase==Phase.LOBBY,"The game has already started.");
        demand(player(id).host,"Only the host can start.");
        demand(players.size()>=MIN_PLAYERS,"Invite at least one other player.");
        for(Player p:players) {
            for(Card card:catalog.cards())for(int i=0;i<card.starterCopies;i++)p.deck.add(card);
            Collections.shuffle(p.deck,rng);
            draw(p,5);
        }
        for(Card card:catalog.cards()) for(int i=0;i<card.marketCopies;i++) marketDeck.add(card);
        Collections.shuffle(marketDeck,rng);
        for(int i=0;i<MARKET_SIZE;i++) refillMarket();
        phase=Phase.PLAYING; revision++;
        message=players.get(0).name+" leads the expedition.";
    }
    public void play(int id,int index) {
        Player p=active(id);
        demand(index>=0 && index<p.hand.size(),"That card is no longer in your hand.");
        Card c=p.hand.remove(index); played.add(c);
        for(EffectSpec spec:c.onPlay){
            EffectPrimitives.Bonus bonus=EffectPrimitives.Bonus.parse(spec);
            supplies+=bonus.supplies(); insight+=bonus.insight(); p.renown+=bonus.renown();
            draw(p,bonus.cards());
        }
        message=p.name+" played "+c.title+"."; revision++;
    }
    public void buy(int id,int index) {
        Player p=active(id);
        demand(index>=0 && index<market.size(),"That offer is no longer available.");
        Card c=market.get(index);
        demand(supplies>=c.cost,"Not enough supplies.");
        supplies-=c.cost; p.discard.add(c); market.remove(index); refillMarket();
        message=p.name+" recruited "+c.title+"."; revision++;
    }
    public void endTurn(int id) {
        Player p=active(id); revision++;
        int gained=insight/3; p.renown+=gained;
        p.discard.addAll(played); played.clear(); p.discard.addAll(p.hand); p.hand.clear();
        draw(p,5); supplies=0; insight=0;
        current++;
        if(current==players.size()) {
            current=0;
            if(round==MAX_ROUNDS || players.stream().anyMatch(x->x.renown>=TARGET_RENOWN)) {
                phase=Phase.FINISHED;
                int best=players.stream().mapToInt(x->x.renown).max().orElse(0);
                StringJoiner winners=new StringJoiner(" & ");
                int count=0;
                for(Player x:players) if(x.renown==best) { winners.add(x.name); count++; }
                message=winners+(count>1?" share first place":" wins")+" with "+best+" renown!";
                return;
            }
            round++;
        }
        message=p.name+" earned "+gained+" renown. "+players.get(current).name+" is up.";
    }
    public View view(int id) {
        Player p=player(id);
        ArrayList<PlayerView> views=new ArrayList<>();
        for(Player x:players) views.add(new PlayerView(x.id,x.name,x.renown,x.deck.size(),x.discard.size(),x.hand.size(),x.host));
        int turn=phase==Phase.PLAYING ? players.get(current).id : 0;
        return new View(revision,phase,id,turn,round,supplies,insight,copy(views),
                copy(p.hand),copy(market),copy(played),message);
    }
    public long revision() { return revision; }
    private static <T> List<T> copy(List<T> input) { return Collections.unmodifiableList(new ArrayList<>(input)); }
    private void refillMarket() {
        if(!marketDeck.isEmpty()) market.add(marketDeck.remove(marketDeck.size()-1));
    }
    private void draw(Player p,int n) {
        for(int i=0;i<n;i++) {
            if(p.deck.isEmpty()) {
                p.deck.addAll(p.discard); p.discard.clear(); Collections.shuffle(p.deck,rng);
            }
            if(p.deck.isEmpty()) break;
            p.hand.add(p.deck.remove(p.deck.size()-1));
        }
    }
    private Player active(int id) {
        demand(phase==Phase.PLAYING,"No active expedition.");
        demand(players.get(current).id==id,"It is not your turn.");
        return player(id);
    }
    private Player player(int id) {
        for(Player p:players) if(p.id==id) return p;
        throw new IllegalArgumentException("Unknown player.");
    }
    private static void demand(boolean value,String error) {
        if(!value) throw new IllegalArgumentException(error);
    }
}
