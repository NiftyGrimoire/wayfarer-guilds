package com.wayfarer.guilds.core;

import java.util.*;
import static com.wayfarer.guilds.core.RulesEngine.Zone.*;

/** Host-authoritative expedition policy over the reusable RulesEngine. */
public final class Game {
    public static final int MIN_PLAYERS=2, MAX_PLAYERS=4, MAX_ROUNDS=10, TARGET_RENOWN=25,
            MARKET_SIZE=5, INITIAL_ACTIONS=2, INITIAL_BUYS=2, HAND_SIZE=5;
    public enum Phase { LOBBY, PLAYING, FINISHED, ABORTED }
    public record PlayerView(int id,String name,int renown,int score,boolean scoreVisible,int deck,int discard,int hand,boolean host) {}
    public record Pile(Card card,int cost,int copies) {}
    public record View(long revision,Phase phase,int you,int turn,int round,int coins,int insight,int actions,int buys,
                       List<PlayerView> players,List<Card> hand,List<Pile> basics,List<Pile> market,
                       List<Card> played,int choosing,RulesEngine.Choice choice,List<Card> revealed,String message) {}
    private record Player(int id,String name,boolean host) {}
    private final Random rng;
    private final boolean practice;
    private final CardCatalog catalog;
    private final RulesEngine engine;
    private final ArrayList<Player> players=new ArrayList<>();
    private final ArrayList<Card> basics=new ArrayList<>(), market=new ArrayList<>();
    private final Deque<Card> rotation=new ArrayDeque<>();
    private List<RulesEngine.Reveal> reveals=Collections.emptyList();
    private Phase phase=Phase.LOBBY;
    private long revision;
    private int nextId=1,round=1;
    private boolean ending,started;
    private String message="Waiting for the expedition.";
    public Game(CardCatalog catalog){this(catalog,new Random());}
    public Game(CardCatalog catalog,Random rng){this(catalog,rng,false);}
    Game(CardCatalog catalog,Random rng,boolean practice){
        this.practice=practice;
        this.catalog=Objects.requireNonNull(catalog);this.rng=Objects.requireNonNull(rng);
        engine=new RulesEngine(catalog,rng);engine.validateCatalogHandlers();
    }
    public Phase phase(){return phase;}
    public long revision(){return revision;}
    public int join(String name,boolean host){
        demand(phase==Phase.LOBBY,"This expedition has already started.");
        demand(players.size()<(practice?1:MAX_PLAYERS),practice?"Practice is for one player.":"Room is full.");
        demand(host?players.isEmpty():!players.isEmpty(),"Wait for the host to connect.");
        name=name.trim();demand(!name.isEmpty()&&name.length()<=24,"Choose a name of 1-24 characters.");
        int id=nextId++;players.add(new Player(id,name,host));message=name+" joined.";revision++;return id;
    }
    public void disconnect(int id){
        Player p=player(id);
        if(phase==Phase.LOBBY&&!p.host()){players.remove(p);message=p.name()+" left.";revision++;}
        else if(phase==Phase.LOBBY||phase==Phase.PLAYING){phase=Phase.ABORTED;message=p.name()+" disconnected. This expedition has ended.";revision++;}
    }
    public void start(int id){
        demand(phase==Phase.LOBBY,"The game has already started.");
        demand(player(id).host(),"Only the host can start.");
        demand(players.size()>=(practice?1:MIN_PLAYERS),"Invite at least one other player.");
        ArrayList<Card> starters=new ArrayList<>(), board=new ArrayList<>();
        for(Card c:catalog.cards()){
            for(int i=0;i<c.starterCopies;i++)starters.add(c);
            if(c.isMarket()){
                // Afflictions scale with the number of possible opponents, up to the catalog maximum.
                int copies=c.types.contains("affliction")?Math.min(c.marketCopies,10*Math.max(1,players.size()-1)):c.marketCopies;
                engine.setSupply(c.id,copies);
                if(isBasic(c))basics.add(c);else board.add(c);
            }
        }
        for(Player p:players){
            engine.addPlayer(p.id());ArrayList<Card> deck=new ArrayList<>(starters);Collections.shuffle(deck,rng);
            for(int i=0;i<deck.size();i++)engine.seed(p.id(),deck.get(i).id,i<HAND_SIZE?HAND:DECK);
        }
        Collections.shuffle(board,rng);rotation.addAll(board);refreshMarket();
        started=true;phase=Phase.PLAYING;engine.startTurn(engine.nextTurn(HAND_SIZE),INITIAL_ACTIONS,INITIAL_BUYS);
        message=practice?"Solo practice started.":players.get(0).name()+" leads the expedition.";changed();
    }
    /** Transport-neutral revision-checked command dispatch shared by LAN and solo play. */
    public void command(int id,String command,long revision,int index,long choiceId,List<String> selected){
        demand(revision==this.revision,"The board changed. Try again.");
        switch(command){
            case "START":start(id);break;
            case "PLAY":play(id,index);break;
            case "BUY":buy(id,index);break;
            case "BASIC":buyBasic(id,index);break;
            case "CHOOSE":choose(id,choiceId,selected);break;
            case "END":endTurn(id);break;
            default:throw new IllegalArgumentException("Unrecognized action.");
        }
    }
    public static boolean isBasic(Card c){return c.types.contains("currency")||c.types.contains("score");}
    public static boolean canPlay(Card c,int actions){return !c.types.contains("score")&&(c.types.contains("currency")||actions>0);}
    public void play(int id,int index){
        Player p=active(id);List<RulesEngine.Instance> hand=engine.zone(id,HAND);
        demand(index>=0&&index<hand.size(),"That card is no longer in your hand.");
        RulesEngine.Instance x=hand.get(index);Card c=x.card();
        demand(canPlay(c,engine.resource(id,"actions")),"This card cannot be played now.");
        engine.play(id,x.id(),1,!c.types.contains("currency"));
        message=p.name()+" played "+c.title+".";changed();
    }
    public void buy(int id,int index){purchase(id,index,market,true);}
    public void buyBasic(int id,int index){purchase(id,index,basics,false);}
    private void purchase(int id,int index,List<Card> cards,boolean rotate){
        Player p=active(id);demand(index>=0&&index<cards.size(),"That offer is no longer available.");
        Card c=cards.get(index);
        demand(engine.pile(c.id)>0,"That pile is empty.");
        demand(engine.resource(id,"buys")>0,"No purchases left.");
        demand(engine.resource(id,"coins")>=engine.cost(id,c),"Not enough coins.");
        engine.buy(id,c.id);
        if(rotate){market.remove(index);rotation.addLast(c);}
        message=p.name()+" acquired "+c.title+".";changed();
    }
    public void endTurn(int id){
        Player p=active(id);
        int gained=engine.resource(id,"insight")/3;
        if(gained>0)engine.resolve(id,Collections.singletonList(new EffectSpec("bonus",Collections.singletonMap("renown",gained))));
        ending=true;engine.endTurn(id);
        message=p.name()+" earned "+gained+" renown from insight.";changed();
    }
    public void choose(int id,long choiceId,List<String> selected){
        demand(phase==Phase.PLAYING,"No active expedition.");player(id);
        engine.submit(id,choiceId,selected);message=player(id).name()+" resolved a choice.";changed();
    }
    private void changed(){
        ArrayList<RulesEngine.Reveal> events=new ArrayList<>(engine.drainReveals());
        if(ending&&choosing()==0&&engine.active()==0){
            ending=false;RulesEngine.Turn next=engine.nextTurn(HAND_SIZE);
            if(!next.extra()&&next.player()==players.get(0).id()){
                if(round>=MAX_ROUNDS||players.stream().anyMatch(p->engine.resource(p.id(),"renown")>=TARGET_RENOWN)){
                    phase=Phase.FINISHED;
                    if(practice)message="Practice complete. Final score: "+engine.score(players.get(0).id())+" points.";
                    else{
                        int best=players.stream().mapToInt(p->engine.score(p.id())).max().orElse(0);
                        StringJoiner winners=new StringJoiner(" & ");int count=0;
                        for(Player p:players)if(engine.score(p.id())==best){winners.add(p.name());count++;}
                        message=winners+(count>1?" share first place":" wins")+" with "+best+" points!";
                    }
                }else round++;
            }
            if(phase==Phase.PLAYING){
                engine.startTurn(next,INITIAL_ACTIONS,INITIAL_BUYS);
                message+=practice?" Your next turn.":" "+player(next.player()).name()+" is up.";
                events.addAll(engine.drainReveals());
            }
        }
        reveals=events;refreshMarket();revision++;
    }
    private int choosing(){
        for(Player p:players)if(engine.pendingChoice(p.id())!=null)return p.id();return 0;
    }
    private void refreshMarket(){
        for(Iterator<Card> it=market.iterator();it.hasNext();){
            Card c=it.next();if(engine.pile(c.id)==0){it.remove();rotation.addLast(c);}
        }
        int attempts=rotation.size();
        while(market.size()<MARKET_SIZE&&attempts-->0&&!rotation.isEmpty()){
            Card c=rotation.removeFirst();
            if(engine.pile(c.id)>0)market.add(c);else rotation.addLast(c);
        }
    }
    public View view(int id){
        player(id);ArrayList<PlayerView> views=new ArrayList<>();
        boolean started=this.started;
        int turn=phase==Phase.PLAYING?engine.active():0;
        for(Player p:players){
            int who=p.id();
            boolean scoreVisible=started&&(who==id||phase==Phase.FINISHED);
            views.add(new PlayerView(who,p.name(),started?engine.resource(who,"renown"):0,
                    scoreVisible?engine.score(who):0,scoreVisible,
                    started?engine.zone(who,DECK).size():0,started?engine.zone(who,DISCARD).size():0,
                    started?engine.zone(who,HAND).size():0,p.host()));
        }
        ArrayList<Card> visible=new ArrayList<>();
        if(phase==Phase.PLAYING)for(RulesEngine.Reveal r:reveals)
            if(r.viewer()==0||r.viewer()==id)for(RulesEngine.Instance x:r.cards())visible.add(x.card());
        return new View(revision,phase,id,turn,round,resource(turn,"coins"),resource(turn,"insight"),resource(turn,"actions"),resource(turn,"buys"),
                copy(views),started?definitions(engine.zone(id,HAND)):Collections.emptyList(),piles(basics,id),piles(market,id),
                turn>0?definitions(engine.zone(turn,PLAY)):Collections.emptyList(),started&&phase==Phase.PLAYING?choosing():0,
                started&&phase==Phase.PLAYING?engine.pendingChoice(id):null,copy(visible),message);
    }
    private int resource(int id,String name){return id==0?0:engine.resource(id,name);}
    private List<Pile> piles(List<Card> cards,int viewer){
        ArrayList<Pile> out=new ArrayList<>();for(Card c:cards)out.add(new Pile(c,engine.cost(viewer,c),engine.pile(c.id)));return copy(out);
    }
    private static List<Card> definitions(List<RulesEngine.Instance> cards){
        ArrayList<Card> out=new ArrayList<>();for(RulesEngine.Instance c:cards)out.add(c.card());return copy(out);
    }
    private static <T> List<T> copy(List<T> list){return Collections.unmodifiableList(new ArrayList<>(list));}
    private Player active(int id){
        demand(phase==Phase.PLAYING,"No active expedition.");
        demand(engine.active()==id,"It is not your turn.");
        demand(!ending&&choosing()==0,"Resolve the pending choice first.");return player(id);
    }
    private Player player(int id){for(Player p:players)if(p.id()==id)return p;throw new IllegalArgumentException("Unknown player.");}
    private static void demand(boolean value,String error){if(!value)throw new IllegalArgumentException(error);}
}
