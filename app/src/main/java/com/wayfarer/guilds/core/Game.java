package com.wayfarer.guilds.core;
import java.util.*;

/** Authoritative Dominion base game (second edition) state over the shared effect kernel. */
public final class Game {
    public static final int MIN_PLAYERS=2, MAX_PLAYERS=4;
    private static final List<String> BASE_IDS=Arrays.asList(
            "copper","silver","gold","estate","duchy","province","curse");
    public enum Phase { LOBBY, PLAYING, FINISHED, ABORTED }
    public enum TurnPhase { ACTION, BUY }
    public record Pile(Card card,int remaining) {}
    public record ChoiceOption(String id,String label) {}
    public record ChoiceView(long id,String prompt,List<ChoiceOption> options,int min,int max,boolean ordered) {
        public ChoiceView { options=Collections.unmodifiableList(new ArrayList<>(options)); }
    }
    public record PlayerView(int id,String name,int victoryPoints,int deck,int discard,int hand,boolean host) {}
    public record View(long revision, Phase phase, int you, int turn, int round, int coins, int actions, int buys,
                       TurnPhase turnPhase, boolean bought, boolean busy,
                       List<PlayerView> players, List<Card> hand, List<Pile> market,
                       List<Card> played, String message, ChoiceView choice) {}
    private static final class Player {
        final int id; final String name; final boolean host;
        Player(int id,String name,boolean host) { this.id=id; this.name=name; this.host=host; }
    }
    private final Random rng;
    private final CardCatalog catalog;
    private final RulesEngine engine;
    private final ArrayList<Player> players=new ArrayList<>();
    private final ArrayList<String> supplyIds=new ArrayList<>();
    private Phase phase=Phase.LOBBY;
    private long revision=0;
    private int nextId=1, round=1;
    private TurnPhase turnPhase=TurnPhase.ACTION;
    private boolean bought, started;
    private Player endingPlayer;
    private String message="Waiting for the host to open a room.";
    public Game(CardCatalog catalog) { this(catalog,new Random()); }
    public Game(CardCatalog catalog,Random rng) {
        this.catalog=Objects.requireNonNull(catalog); this.rng=Objects.requireNonNull(rng);
        this.engine=new RulesEngine(catalog,rng);
        engine.validateCatalogHandlers();
        for(String id:BASE_IDS) catalog.byId(id);
    }
    public Phase phase() { return phase; }

    public int join(String name,boolean host) {
        demand(phase==Phase.LOBBY,"This game has already started.");
        demand(players.size()<MAX_PLAYERS,"Room is full.");
        demand(host ? players.isEmpty() : !players.isEmpty(),"Wait for the host to connect.");
        name=name.trim();
        demand(!name.isEmpty()&&name.length()<=24,"Choose a name of 1–24 characters.");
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
            phase=Phase.ABORTED; message=p.name+" disconnected. This game has ended."; revision++;
        }
    }
    public void start(int id) {
        demand(phase==Phase.LOBBY,"The game has already started.");
        demand(player(id).host,"Only the host can start.");
        demand(players.size()>=MIN_PLAYERS,"Invite at least one other player.");
        List<Card> kingdom=new ArrayList<>();
        for(Card card:catalog.cards()) if(!BASE_IDS.contains(card.id)&&card.marketCopies>0) kingdom.add(card);
        demand(kingdom.size()>=10,"The catalog needs at least 10 Kingdom cards.");
        for(Player p:players) engine.addPlayer(p.id);
        for(Player p:players) {
            for(Card card:catalog.cards()) for(int i=0;i<card.starterCopies;i++) engine.seed(p.id,card.id,RulesEngine.Zone.DECK);
            engine.shuffleDeck(p.id);
            engine.drawCards(p.id,5);
        }
        Collections.shuffle(kingdom,rng);
        int playerCount=players.size();
        engine.setSupply("copper",60-7*playerCount);
        engine.setSupply("silver",40);
        engine.setSupply("gold",30);
        int victorySupply=playerCount==2?8:12;
        engine.setSupply("estate",victorySupply);
        engine.setSupply("duchy",victorySupply);
        engine.setSupply("province",victorySupply);
        engine.setSupply("curse",playerCount==2?10:playerCount==3?20:30);
        supplyIds.addAll(BASE_IDS);
        for(int i=0;i<10;i++) {
            Card card=kingdom.get(i);
            String pileId=card.id;
            engine.setSupply(pileId,card.types.contains("victory")?victorySupply:10);
            supplyIds.add(pileId);
        }
        started=true;
        RulesEngine.Turn first=engine.nextTurn(5);
        engine.startTurn(first,1,1);
        settle();
        turnPhase=TurnPhase.ACTION; bought=false;
        phase=Phase.PLAYING; round=1; revision++;
        message=nameFor(first.player())+" goes first.";
    }
    public void play(int id,int index) {
        Player p=active(id);
        demand(!engine.busy(),"Resolve the current choice first.");
        List<RulesEngine.Instance> hand=engine.zone(id,RulesEngine.Zone.HAND);
        demand(index>=0&&index<hand.size(),"That card is no longer in your hand.");
        RulesEngine.Instance instance=hand.get(index);
        Card card=instance.card();
        demand(canPlay(card),"That card cannot be played.");
        boolean action=card.types.contains("action");
        if(action) {
            demand(turnPhase==TurnPhase.ACTION,"You are in the Buy phase; you cannot play Actions now.");
            demand(engine.resource(id,"actions")>0,"No actions left this turn.");
        } else {
            demand(!bought,"You cannot play Treasures after buying a card.");
        }
        engine.play(id,instance.id(),1,action);
        if(!action) turnPhase=TurnPhase.BUY;
        settle();
        message=p.name+" played "+card.title+"."; revision++;
    }
    public void choose(int id,long choiceId,List<String> selected) {
        demand(phase==Phase.PLAYING&&started,"There is no pending choice.");
        demand(selected!=null,"Invalid selection.");
        engine.submit(id,choiceId,selected);
        settle();
        if(endingPlayer!=null&&!engine.busy()&&engine.active()==0) {
            Player p=endingPlayer;
            endingPlayer=null;
            advanceAfterEndTurn(p);
        }
        revision++;
    }
    public void buy(int id,int index) {
        Player p=active(id);
        demand(!engine.busy(),"Resolve the current choice first.");
        demand(index>=0&&index<supplyIds.size(),"That pile is not available.");
        Card card=catalog.byId(supplyIds.get(index));
        demand(engine.pile(card.id)>0,"That pile is empty.");
        demand(engine.resource(id,"buys")>0,"No buys left this turn.");
        demand(engine.resource(id,"coins")>=engine.cost(id,card),"Not enough coins.");
        engine.buy(id,card.id);
        turnPhase=TurnPhase.BUY; bought=true;
        settle();
        message=p.name+" bought "+card.title+"."; revision++;
    }
    public void endTurn(int id) {
        Player p=active(id);
        demand(endingPlayer==null&&!engine.busy(),"Resolve the current choice first.");
        engine.endTurn(id);
        settle();
        revision++;
        if(engine.busy()||engine.active()!=0) {
            endingPlayer=p;
            message=p.name+" is resolving end-of-turn effects.";
            return;
        }
        advanceAfterEndTurn(p);
    }
    private void advanceAfterEndTurn(Player p) {
        if(engine.pile("province")==0||engine.emptySupplyPiles()>=3) {
            finish();
            return;
        }
        RulesEngine.Turn next=engine.nextTurn(5);
        engine.startTurn(next,1,1);
        settle();
        turnPhase=TurnPhase.ACTION; bought=false;
        if(next.player()==players.get(0).id) round++;
        message=p.name+" ended the turn. "+nameFor(next.player())+" is up.";
    }
    /** Reveals are not part of the current wire snapshot; drain them so a long game cannot grow memory without bound. */
    private void settle() { engine.drainReveals(); }
    private void finish() {
        phase=Phase.FINISHED;
        int best=Integer.MIN_VALUE;
        for(Player p:players) best=Math.max(best,engine.score(p.id));
        List<Player> top=new ArrayList<>();
        for(Player p:players) if(engine.score(p.id)==best) top.add(p);
        int fewest=Integer.MAX_VALUE;
        for(Player p:top) fewest=Math.min(fewest,engine.turnCount(p.id));
        StringJoiner winners=new StringJoiner(" & ");
        int count=0;
        for(Player p:top) if(engine.turnCount(p.id)==fewest) { winners.add(p.name); count++; }
        message=winners+(count>1?" share the victory with "+best+" victory points!":
                " wins with "+best+" victory points!");
    }
    public View view(int id) {
        player(id);
        ArrayList<PlayerView> views=new ArrayList<>();
        for(Player p:players) views.add(new PlayerView(p.id,p.name,started?engine.score(p.id):0,
                started?engine.zone(p.id,RulesEngine.Zone.DECK).size():0,
                started?engine.zone(p.id,RulesEngine.Zone.DISCARD).size():0,
                started?engine.zone(p.id,RulesEngine.Zone.HAND).size():0,p.host));
        int active=phase==Phase.PLAYING&&started?engine.active():0;
        List<Card> hand=new ArrayList<>();
        if(started) for(RulesEngine.Instance card:engine.zone(id,RulesEngine.Zone.HAND)) hand.add(card.card());
        List<Pile> market=new ArrayList<>();
        if(started) for(String cardId:supplyIds) market.add(new Pile(catalog.byId(cardId),engine.pile(cardId)));
        List<Card> played=new ArrayList<>();
        if(active>0) for(RulesEngine.Instance card:engine.zone(active,RulesEngine.Zone.PLAY)) played.add(card.card());
        ChoiceView choice=null;
        if(phase==Phase.PLAYING&&started) {
            RulesEngine.Choice pending=engine.pendingChoice(id);
            if(pending!=null) {
                List<ChoiceOption> options=new ArrayList<>();
                for(RulesEngine.Option option:pending.options()) options.add(new ChoiceOption(option.id(),option.label()));
                choice=new ChoiceView(pending.id(),pending.prompt(),options,pending.min(),pending.max(),pending.ordered());
            }
        }
        int coins=active>0?engine.resource(active,"coins"):0;
        int actions=active>0?engine.resource(active,"actions"):0;
        int buys=active>0?engine.resource(active,"buys"):0;
        boolean busy=phase==Phase.PLAYING&&started&&engine.busy();
        return new View(revision,phase,id,active,round,coins,actions,buys,
                active>0?turnPhase:TurnPhase.ACTION,active>0&&bought,busy,
                Collections.unmodifiableList(views),Collections.unmodifiableList(hand),
                Collections.unmodifiableList(market),Collections.unmodifiableList(played),message,choice);
    }
    public long revision() { return revision; }
    private static boolean canPlay(Card card) {
        return card.types.contains("action")||card.types.contains("treasure");
    }
    private String nameFor(int id) {

        for(Player p:players) if(p.id==id) return p.name;
        return "Player";
    }
    private Player active(int id) {
        demand(phase==Phase.PLAYING&&started,"No active game.");
        demand(engine.active()==id,"It is not your turn.");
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
