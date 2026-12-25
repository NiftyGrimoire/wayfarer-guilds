package com.wayfarer.guilds.core;

import java.util.*;
import java.util.function.Consumer;

/**
 * General-purpose, deterministic card resolution kernel. This is separate from turn policy and UI.
 * The host must serialize access. Decisions suspend the queue; no thread waits for a client.
 */
public final class RulesEngine {
    public enum Zone { HAND, DECK, DISCARD, PLAY, SET_ASIDE, ISLAND_MAT, NATIVE_MAT, TRASH }
    public record Instance(long id,Card card) {}
    public record Option(String id,String label) {}
    public record Choice(long id,int player,String prompt,List<Option> options,int min,int max,boolean ordered) {
        public Choice { options=Collections.unmodifiableList(new ArrayList<>(options)); }
    }
    public record Reveal(int viewer,List<Instance> cards) {
        public Reveal { cards=Collections.unmodifiableList(new ArrayList<>(cards)); }
        // viewer 0 is public; otherwise send only to that player.
    }
    public record Turn(int player,int handSize,boolean extra) {}
    public record Filter(String type,int minCost,int maxCost,String notId) {
        public static Filter any(){return new Filter("",0,10000,"");}
        public boolean accepts(Card card,int cost) {
            return (type.isEmpty()||card.types.contains(type))&&cost>=minCost&&cost<=maxCost&&!card.id.equals(notId);
        }
    }
    public static final class Event {
        public final String name; public final int actor,target; public final Instance card;
        private boolean cancelled;
        Event(String name,int actor,int target,Instance card){this.name=name;this.actor=actor;this.target=target;this.card=card;}
        public boolean cancelled(){return cancelled;}
    }
    private static final class Player {
        final EnumMap<Zone,ArrayList<Instance>> zones=new EnumMap<>(Zone.class);
        final Map<String,Integer> resources=new HashMap<>(),tokens=new HashMap<>();
        int turns, actionsPlayed; boolean boughtVictory;
        Player(){for(Zone z:Zone.values()) zones.put(z,new ArrayList<>());}
    }
    private record Delay(int player,int due,Instance source,List<EffectSpec> effects,boolean hold,List<Instance> returning,Zone destination) {}
    private record CostChange(int player,String type,int delta) {}
    private record Pending(Choice choice,Consumer<List<String>> accept) {}
    public interface Handler { void apply(Context context,EffectSpec spec); }
    public interface ScoreHandler { int score(RulesEngine engine,int player,Card card,EffectSpec spec); }
    private final CardCatalog catalog;
    private final Random random;
    private final LinkedHashMap<Integer,Player> players=new LinkedHashMap<>();
    private final LinkedHashMap<String,Integer> supply=new LinkedHashMap<>();
    private final Map<String,Map<String,Integer>> pileTokens=new HashMap<>();
    private final ArrayList<Instance> trash=new ArrayList<>();
    private final ArrayList<CostChange> costChanges=new ArrayList<>();
    private final ArrayList<Delay> delayed=new ArrayList<>();
    private final Set<Long> inactiveTriggers=new HashSet<>();
    private final Map<Long,Long> attachments=new HashMap<>();
    private final Map<Integer,List<Card>> lastTurnGains=new HashMap<>(), turnGains=new HashMap<>();
    private final ArrayDeque<Turn> extraTurns=new ArrayDeque<>();
    private final ArrayDeque<Runnable> queue=new ArrayDeque<>();
    private final ArrayList<Reveal> reveals=new ArrayList<>();
    private final Map<String,Handler> handlers=new LinkedHashMap<>();
    private final Map<String,ScoreHandler> scores=new LinkedHashMap<>();
    private long nextCard=1,nextChoice=1;
    private int active,normalCursor,turnSerial,lastTurnPlayer;
    private Pending pending;
    private boolean pumping,failed;

    public RulesEngine(CardCatalog catalog,Random random) {
        this.catalog=Objects.requireNonNull(catalog);this.random=Objects.requireNonNull(random);
        EffectPrimitives.install(this);
        DominionEffects.install(this);
        ExpansionEffects.install(this);
    }
    public CardCatalog catalog(){return catalog;}
    public void register(String name,Handler handler){
        if(handlers.putIfAbsent(name,Objects.requireNonNull(handler))!=null)throw new IllegalArgumentException("Duplicate effect "+name);
    }
    public void registerScore(String name,ScoreHandler handler){
        if(scores.putIfAbsent(name,Objects.requireNonNull(handler))!=null)throw new IllegalArgumentException("Duplicate score "+name);
    }
    public Set<String> effectNames(){return Collections.unmodifiableSet(new LinkedHashSet<>(handlers.keySet()));}
    public void validateCatalogHandlers(){
        for(Card card:catalog.cards()){
            validateEffects(card.onPlay);for(Card.Trigger t:card.triggers)validateEffects(t.effects());
            if(card.score!=null)require(scores.containsKey(card.score.effect()),"Unknown score handler "+card.score.effect());
        }
    }
    private void validateEffects(List<EffectSpec> effects){
            for(EffectSpec e:effects){require(handlers.containsKey(e.effect()),"Unknown effect handler "+e.effect());
            if(e.parameters().containsKey("effects"))validateEffects(e.effects("effects"));
            for(String key:Arrays.asList("met","unmet","reward")) {
                Object nested=e.parameters().get(key);
                if(nested instanceof Map && ((Map<?,?>)nested).containsKey("effect"))
                    validateEffects(Collections.singletonList(EffectSpec.from(nested)));
                else if(nested instanceof List) validateEffects(e.effects(key));
            }
            if(e.effect().equals("choose"))for(Object opt:Json.array(e.parameters().get("options"),"options")){
                for(Object spec:Json.array(Json.object(opt,"option").get("effects"),"effects"))validateEffects(Collections.singletonList(EffectSpec.from(spec)));
            }
        }
    }
    public void addPlayer(int id){
        idle();if(id<=0||players.putIfAbsent(id,new Player())!=null)throw new IllegalArgumentException("Duplicate player");
    }
    public void setSupply(String id,int copies){
        idle();catalog.byId(id);require(copies>=0&&copies<=256,"Invalid pile size");supply.put(id,copies);
    }
    public int pile(String id){return supply.getOrDefault(id,0);}
    public void removeSupply(String id){idle();require(pile(id)>0,"Supply pile is empty");supply.put(id,pile(id)-1);}
    public List<String> supplyIds(){return Collections.unmodifiableList(new ArrayList<>(supply.keySet()));}
    public int emptySupplyPiles(){int empty=0;for(int count:supply.values())if(count==0)empty++;return empty;}
    public int resource(int player,String name){return player(player).resources.getOrDefault(name,0);}
    public int token(int player,String name){return player(player).tokens.getOrDefault(name,0);}
    public int turnCount(int player){return player(player).turns;}
    public int turnSerial(){return turnSerial;}
    public int previousTurnPlayer(){return lastTurnPlayer;}
    public int playedActions(int player){return player(player).actionsPlayed;}
    public void attach(Instance source,Instance target){
        require(source!=null&&target!=null,"Cannot attach missing cards");attachments.put(source.id,target.id);
    }
    public Instance attachedIn(int owner,Zone zone,Instance source){
        if(source==null)return null;Long id=attachments.get(source.id);if(id==null)return null;
        for(Instance card:list(owner,zone))if(card.id==id)return card;return null;
    }
    public List<Integer> playerIds(){return Collections.unmodifiableList(new ArrayList<>(players.keySet()));}
    public List<Card> lastTurnGains(int player){return Collections.unmodifiableList(new ArrayList<>(lastTurnGains.getOrDefault(player,Collections.emptyList())));}
    public boolean busy(){return pending!=null||pumping||!queue.isEmpty()||failed;}
    public void drawCards(int player,int count){idle();player(player);require(count>=0&&count<=256,"Invalid draw count");drawTo(actorContext(player),count);}
    public int pileToken(String id,String name){return pileTokens.getOrDefault(id,Collections.emptyMap()).getOrDefault(name,0);}
    public List<Instance> zone(int owner,Zone zone){return Collections.unmodifiableList(new ArrayList<>(list(owner,zone)));}
    public List<Instance> owned(int owner){
        ArrayList<Instance> all=new ArrayList<>();
        for(Zone z:Zone.values())if(z!=Zone.TRASH)all.addAll(list(owner,z));return Collections.unmodifiableList(all);
    }
    public int active(){return active;}
    public Choice pendingChoice(int player){return pending!=null&&pending.choice.player()==player?pending.choice:null;}
    public List<Reveal> drainReveals(){
        // The host must route individual reveal records to their specified audience.
        List<Reveal> result=new ArrayList<>(reveals);reveals.clear();return result;
    }
    public Instance seed(int owner,String id,Zone zone){
        idle();require(zone!=Zone.TRASH,"Seed an owned card");
        Instance card=new Instance(nextCard++,catalog.byId(id));list(owner,zone).add(card);return card;
    }
    public void shuffleDeck(int owner){idle();Collections.shuffle(list(owner,Zone.DECK),random);}
    public int cost(int owner,Card card){
        int price=card.cost;
        for(CostChange change:costChanges)if((change.player==0||change.player==owner)&&(change.type.isEmpty()||card.types.contains(change.type)))price=Math.addExact(price,change.delta);
        return Math.max(0,price);
    }
    public int score(int owner) {
        int total=Math.addExact(resource(owner,"renown"),token(owner,"vp"));
        for(Instance c:owned(owner))if(c.card.score!=null){
            EffectSpec spec=c.card.score;ScoreHandler handler=scores.get(spec.effect());
            require(handler!=null,"Unknown score "+spec.effect());total=Math.addExact(total,handler.score(this,owner,c.card,spec));
        }
        return total;
    }
    public void resolve(int actor,List<EffectSpec> effects) {
        idle();player(actor);sequence(new Context(actor,null,null,""),effects);pump();
    }
    public void play(int actor,long instance,int times,boolean consumeAction){
        idle();require(active==0||active==actor,"Not your turn");
        Instance card=find(actor,Zone.HAND,instance);
        require(times>=1&&times<=10,"Invalid repeat count");
        if(consumeAction)require(resource(actor,"actions")>0,"No actions left");
        if(consumeAction)adjust(player(actor).resources,"actions",-1);
        inactiveTriggers.remove(card.id);
        list(actor,Zone.HAND).remove(card);list(actor,Zone.PLAY).add(card);
        enqueuePlay(actor,card,times);pump();
    }
    public void buy(int actor,String id){
        idle();require(active==0||active==actor,"Not your turn");
        Card card=catalog.byId(id);int price=cost(actor,card);
        require(pile(id)>0&&resource(actor,"buys")>0&&resource(actor,"coins")>=price,"Invalid purchase");
        adjust(player(actor).resources,"buys",-1);adjust(player(actor).resources,"coins",-price);
        if(card.types.contains("victory"))player(actor).boughtVictory=true;
        // Reserve the physical card before triggers can gain from the same pile.
        supply.put(id,pile(id)-1);Instance gained=new Instance(nextCard++,card);
        Event buy=new Event("buy",actor,actor,gained);
        event(buy,()->{
            enqueueGain(actor,gained,Zone.DISCARD,false);
        });pump();
    }
    public void startTurn(Turn turn,int initialActions,int initialBuys){
        idle();require(active==0,"Previous turn still active");
        Player p=player(turn.player);active=turn.player;p.turns++;turnSerial++;
        turnGains.put(active,new ArrayList<>());
        p.actionsPlayed=0;p.boughtVictory=false;
        p.resources.put("actions",initialActions);p.resources.put("buys",initialBuys);
        p.resources.put("coins",0);p.resources.put("supplies",0);p.resources.put("insight",0);
        drawTo(actorContext(active),Math.max(0,turn.handSize-list(active,Zone.HAND).size()));
        int owner=active;List<Delay> due=new ArrayList<>();
        for(Delay d:delayed)if(d.player==owner&&d.due<=p.turns)due.add(d);
        for(Delay d:due)if(d.hold&&d.source!=null)inactiveTriggers.add(d.source.id);
        Event event=new Event("turnStart",owner,owner,null);
        event(event,()->scheduleDueDelays(owner,event,new ArrayList<>(due)));pump();
    }
    /** Resolve due Duration effects one at a time, letting the player choose their order. */
    private void scheduleDueDelays(int owner,Event event,List<Delay> remaining){
        for(int i=remaining.size()-1;i>=0;i--){
            Delay d=remaining.get(i);
            if(!delayed.contains(d)){remaining.remove(i);continue;}
            if(d.effects.isEmpty()&&d.returning.isEmpty()){delayed.remove(d);remaining.remove(i);}
        }
        if(remaining.isEmpty())return;
        if(remaining.size()==1){
            Delay d=remaining.remove(0);
            resolveDueDelay(owner,event,d,()->scheduleDueDelays(owner,event,remaining));
            return;
        }
        List<Option> options=new ArrayList<>();
        for(int i=0;i<remaining.size();i++){
            Delay d=remaining.get(i);String label=d.source==null?"Duration effect":d.source.card.title;
            options.add(new Option(Integer.toString(i),label));
        }
        Context c=new Context(owner,null,event,"after");
        c.choose("Choose the next Duration card to resolve",options,1,1,false,ids->{
            Delay d=remaining.remove(Integer.parseInt(ids.get(0)));
            resolveDueDelay(owner,event,d,()->scheduleDueDelays(owner,event,remaining));
        });
    }
    private void resolveDueDelay(int owner,Event event,Delay d,Runnable continuation){
        queue.addFirst(()->{
            Context c=new Context(owner,d.source,event,"after");
            queue.addFirst(continuation);
            queue.addFirst(()->{
                List<Instance> remaining=new ArrayList<>();
                for(Instance card:d.returning)if(list(owner,Zone.SET_ASIDE).contains(card))remaining.add(card);
                if(!remaining.isEmpty())c.moveAll(remaining,Zone.SET_ASIDE,d.destination,false);
                delayed.remove(d);
            });
            sequence(c,d.effects);
        });
    }
    public void endTurn(int actor){
        idle();require(active==actor,"Not your turn");
        queue.addFirst(()->{
            for(Instance c:new ArrayList<>(list(actor,Zone.HAND)))rawMove(actor,Zone.HAND,actor,Zone.DISCARD,c,false);
            for(Instance c:new ArrayList<>(list(actor,Zone.PLAY))) {
                boolean held=false;for(Delay d:delayed)if(d.hold&&d.source!=null&&d.source.id==c.id){held=true;break;}
                if(!held)rawMove(actor,Zone.PLAY,actor,Zone.DISCARD,c,false);
            }
            lastTurnGains.put(actor,new ArrayList<>(turnGains.getOrDefault(actor,Collections.emptyList())));
            turnGains.put(actor,new ArrayList<>());
            costChanges.clear();lastTurnPlayer=actor;active=0;
        });
        event(new Event("turnEnd",actor,actor,null),()->{});pump();
    }
    public Turn nextTurn(int normalHandSize){
        idle();require(active==0&&!players.isEmpty(),"Cannot advance turn");
        if(!extraTurns.isEmpty())return extraTurns.removeFirst();
        List<Integer> ids=new ArrayList<>(players.keySet());int owner=ids.get(normalCursor%ids.size());normalCursor++;
        return new Turn(owner,normalHandSize,false);
    }
    public void submit(int player,long choiceId,List<String> selected){
        require(!failed&&pending!=null&&pending.choice.player==player&&pending.choice.id==choiceId,"No matching choice");
        Choice c=pending.choice;List<String> selection=new ArrayList<>(selected);
        Set<String> allowed=new HashSet<>();for(Option o:c.options)allowed.add(o.id);
        require(selection.size()>=c.min&&selection.size()<=c.max&&new HashSet<>(selection).size()==selection.size()&&allowed.containsAll(selection),"Invalid selection");
        Consumer<List<String>> accept=pending.accept;pending=null;
        queue.addFirst(()->accept.accept(Collections.unmodifiableList(selection)));pump();
    }
    private void idle(){require(!failed&&!pumping&&pending==null&&queue.isEmpty(),"Resolution is busy or failed");}
    private void pump(){
        if(pumping)return;pumping=true;int steps=0;
        try{
            while(pending==null&&!queue.isEmpty()){
                if(++steps>10000)throw new IllegalStateException("Effect resolution limit exceeded");
                queue.removeFirst().run();
            }
        }catch(RuntimeException e){failed=true;queue.clear();pending=null;throw e;}
        finally{pumping=false;}
    }
    private Context actorContext(int actor){return new Context(actor,null,null,"");}
    private Player player(int id){Player p=players.get(id);require(p!=null,"Unknown player "+id);return p;}
    private ArrayList<Instance> list(int owner,Zone zone){return zone==Zone.TRASH?trash:player(owner).zones.get(zone);}
    private Instance find(int owner,Zone zone,long id){
        for(Instance instance:list(owner,zone))if(instance.id==id)return instance;
        throw new IllegalArgumentException("Card is not in the selected zone");
    }
    private void rawMove(int fromPlayer,Zone from,int toPlayer,Zone to,Instance card,boolean bottom){
        require(list(fromPlayer,from).remove(card),"Card moved before resolution");
        List<Instance> target=list(toPlayer,to);if(bottom)target.add(0,card);else target.add(card);
    }
    private static void require(boolean ok,String error){if(!ok)throw new IllegalArgumentException(error);}
    private static void adjust(Map<String,Integer> map,String key,int delta){
        int result=Math.addExact(map.getOrDefault(key,0),delta);require(result>=0&&result<=1000000,"Resource out of bounds");map.put(key,result);
    }
    private void refill(int owner){
        List<Instance> deck=list(owner,Zone.DECK),discard=list(owner,Zone.DISCARD);
        if(deck.isEmpty()){deck.addAll(discard);discard.clear();Collections.shuffle(deck,random);}
    }
    private void drawTo(Context c,int amount){
        require(amount>=0&&amount<=256,"Invalid draw count");
        for(int i=0;i<amount;i++){refill(c.actor);List<Instance> deck=list(c.actor,Zone.DECK);if(deck.isEmpty())break;
            list(c.actor,Zone.HAND).add(deck.remove(deck.size()-1));}
    }
    private void sequence(Context context,List<EffectSpec> effects){
        for(int i=effects.size()-1;i>=0;i--){
            EffectSpec spec=effects.get(i);
            queue.addFirst(()->{Handler h=handlers.get(spec.effect());require(h!=null,"Unknown effect "+spec.effect());h.apply(context,spec);});
        }
    }
    private void enqueuePlay(int actor,Instance card,int times){
        for(int i=0;i<times;i++)queue.addFirst(()->{
            if(card.card().types.contains("action"))player(actor).actionsPlayed++;
            Event e=new Event("play",actor,actor,card);
            event(e,()->sequence(new Context(actor,card,e,"after"),card.card.onPlay));
        });
    }
    private void enqueueGain(int actor,Instance card,Zone destination,boolean bottom){
        Event e=new Event("gain",actor,actor,card);
        event(e,()->{
            if(bottom)list(actor,destination).add(0,card);else list(actor,destination).add(card);
            turnGains.computeIfAbsent(actor,k->new ArrayList<>()).add(card.card());
        });
    }
    private void event(Event event,Runnable body){
        queue.addFirst(()->triggerWindow(event,"after"));
        queue.addFirst(()->{if(!event.cancelled)body.run();});
        queue.addFirst(()->triggerWindow(event,"before"));
    }
    private void triggerWindow(Event event,String timing){
        List<Runnable> tasks=new ArrayList<>();
        int eventOwner=event.target>0?event.target:event.actor;
        if(!players.containsKey(eventOwner))return;
        List<Integer> scanOwners=event.name.equals("play")||event.name.equals("gain")
                ?new ArrayList<>(players.keySet()):Collections.singletonList(eventOwner);
        for(int owner:scanOwners)for(Zone zone:Zone.values()){
            // Trash triggers are tied to the card in the event, not every card globally.
            Collection<Instance> instances=zone==Zone.TRASH?(event.card!=null&&trash.contains(event.card)?Collections.singletonList(event.card):Collections.emptyList()):new ArrayList<>(list(owner,zone));
            for(Instance instance:instances)for(Card.Trigger trigger:instance.card.triggers){
                if(inactiveTriggers.contains(instance.id))continue;
                if(!trigger.event().equals(event.name)||!trigger.timing().equals(timing)||!EffectPrimitives.zone(trigger.zone()).equals(zone))continue;
                if(trigger.scope().equals("self")&&(event.card==null||event.card.id!=instance.id))continue;
                int triggerOwner=owner;
                tasks.add(()->{
                    if(!list(triggerOwner,zone).contains(instance))return;
                    Context c=new Context(triggerOwner,instance,event,timing);
                    if(trigger.optional()) c.choose("Use "+instance.card.title+"?",Arrays.asList(new Option("yes","Yes"),new Option("no","No")),1,1,false,ids->{
                        if(ids.get(0).equals("yes"))sequence(c,trigger.effects());
                    });
                    else sequence(c,trigger.effects());
                });
            }
        }
        for(int i=tasks.size()-1;i>=0;i--)queue.addFirst(tasks.get(i));
    }

    /** Java handlers compose these primitives; they never need a JSON expression language. */
    public final class Context {
        public final int actor; public final Instance source; public final Event event; private final String timing;
        Context(int actor,Instance source,Event event,String timing){this.actor=actor;this.source=source;this.event=event;this.timing=timing;}
        public RulesEngine engine(){return RulesEngine.this;}
        public void effects(List<EffectSpec> effects){sequence(this,effects);}
        public void after(Runnable continuation){queue.addFirst(continuation);}
        public Context forPlayer(int player){RulesEngine.this.player(player);return new Context(player,source,event,timing);}
        public List<Integer> players(){return playerIds();}
        public List<Card> lastTurnGains(){return RulesEngine.this.lastTurnGains(actor);}
        public boolean boughtVictory(){return player(actor).boughtVictory;}
        public void eachPlayer(boolean includeSelf,List<EffectSpec> effects){List<Integer> ids=new ArrayList<>(players.keySet());if(!includeSelf)ids.remove(Integer.valueOf(actor));for(int i=ids.size()-1;i>=0;i--)sequence(forPlayer(ids.get(i)),effects);}
        public void bonus(String resource,int amount){adjust(player(actor).resources,resource,amount);}
        public void draw(int amount){drawTo(this,amount);}
        public void token(String name,int delta){adjust(player(actor).tokens,name,delta);}
        public void setToken(String name,int value){require(value>=0&&value<=1000000,"Token out of bounds");player(actor).tokens.put(name,value);}
        public void pileToken(String id,String name,int delta){
            require(supply.containsKey(id),"Unknown pile");adjust(pileTokens.computeIfAbsent(id,k->new HashMap<>()),name,delta);
        }
        public void removeSupply(String id){require(pile(id)>0,"Supply pile is empty");supply.put(id,pile(id)-1);}
        public int count(Zone zone,Filter filter){int n=0;for(Instance c:list(actor,zone))if(filter.accepts(c.card,cost(actor,c.card)))n++;return n;}
        public List<Instance> matching(Zone zone,Filter filter){
            ArrayList<Instance> result=new ArrayList<>();for(Instance c:list(actor,zone))if(filter.accepts(c.card,cost(actor,c.card)))result.add(c);return result;
        }
        public void choose(String prompt,List<Option> options,int min,int max,boolean ordered,Consumer<List<String>> callback){
            require(pending==null&&min>=0&&max>=min,"Invalid choice bounds");
            Set<String> ids=new HashSet<>();for(Option o:options)require(ids.add(o.id),"Duplicate choice option");
            int available=Math.min(max,options.size()),required=Math.min(min,available);
            if(available==0){queue.addFirst(()->callback.accept(Collections.emptyList()));return;}
            pending=new Pending(new Choice(nextChoice++,actor,prompt,options,required,available,ordered),callback);
        }
        public void select(Zone zone,Filter filter,int min,int max,boolean ordered,Consumer<List<Instance>> callback){
            require(zone!=Zone.DECK,"Inspect cards before selecting from a hidden deck");
            selectCards(matching(zone,filter),"Choose cards from "+zone.name().toLowerCase(Locale.ROOT),min,max,ordered,callback);
        }
        public void selectCards(List<Instance> cards,String prompt,int min,int max,boolean ordered,Consumer<List<Instance>> callback){
            Map<String,Instance> byId=new LinkedHashMap<>();List<Option> options=new ArrayList<>();
            for(Instance c:cards){String id=String.valueOf(c.id);byId.put(id,c);options.add(new Option(id,c.card.title));}
            choose(prompt,options,min,max,ordered,ids->{List<Instance> selected=new ArrayList<>();for(String id:ids)selected.add(byId.get(id));callback.accept(selected);});
        }
        public void move(Instance card,Zone from,Zone to,boolean bottom){
            String event=to==Zone.TRASH?"trash":to==Zone.DISCARD?"discard":"";
            if(!event.isEmpty())event(new Event(event,actor,actor,card),()->rawMove(actor,from,actor,to,card,bottom));
            else rawMove(actor,from,actor,to,card,bottom);
        }
        /** Move a card from another owned zone into the deck at a public position counted from the top. */
        public void moveToDeckPosition(Instance card,Zone from,int fromTop){
            require(from!=Zone.DECK&&from!=Zone.TRASH,"Invalid deck placement");
            List<Instance> source=list(actor,from);require(source.remove(card),"Card moved before resolution");
            List<Instance> deck=list(actor,Zone.DECK);require(fromTop>=0&&fromTop<=deck.size(),"Invalid deck position");
            deck.add(deck.size()-fromTop,card);
        }
        public void moveAll(List<Instance> cards,Zone from,Zone to,boolean bottom){
            // First selected is topmost for top-deck moves. Queue insertion is reversed
            // because the resolver executes the deque from the front.
            List<Instance> execution=new ArrayList<>(cards);
            if(to==Zone.DECK&&!bottom) Collections.reverse(execution);
            for(int i=execution.size()-1;i>=0;i--) {
                Instance card=execution.get(i);
                queue.addFirst(()->move(card,from,to,bottom));
            }
        }
        public void gain(String id,Zone destination,boolean bottom){
            require(destination!=Zone.TRASH&&pile(id)>0,"Card unavailable");Card card=catalog.byId(id);
            supply.put(id,pile(id)-1);enqueueGain(actor,new Instance(nextCard++,card),destination,bottom);
        }
        public Instance gainUntil(String id,Zone destination,int turns,Zone returnDestination,boolean hold){
            require(destination!=Zone.TRASH&&returnDestination!=Zone.TRASH&&pile(id)>0,"Card unavailable");
            Card card=catalog.byId(id);supply.put(id,pile(id)-1);
            Instance gained=new Instance(nextCard++,card);
            enqueueGain(actor,gained,destination,false);
            delayed.add(new Delay(actor,player(actor).turns+turns,source,Collections.emptyList(),hold,
                    Collections.singletonList(gained),returnDestination));
            return gained;
        }
        public void transfer(Instance card,Zone from,int recipient,Zone to,boolean bottom){
            require(from!=Zone.TRASH&&to!=Zone.TRASH,"Use gain or trash for unowned cards");player(recipient);
            rawMove(actor,from,recipient,to,card,bottom);
        }
        public void returnToSupply(Instance card,Zone from){
            require(from!=Zone.TRASH&&supply.containsKey(card.card.id),"No matching supply pile");
            require(list(actor,from).remove(card),"Card is not in its expected zone");supply.put(card.card.id,pile(card.card.id)+1);
        }
        public void gainFromTrash(Instance card,Zone destination){
            require(destination!=Zone.TRASH&&trash.contains(card),"Card not in trash");
            event(new Event("gain",actor,actor,card),()->{
                rawMove(actor,Zone.TRASH,actor,destination,card,false);
                turnGains.computeIfAbsent(actor,k->new ArrayList<>()).add(card.card());
            });
        }
        public List<String> eligiblePiles(Filter filter){
            List<String> result=new ArrayList<>();for(String id:supply.keySet())if(pile(id)>0&&filter.accepts(catalog.byId(id),cost(actor,catalog.byId(id))))result.add(id);return result;
        }
        public List<Instance> inspectTop(int amount,boolean publicly){
            require(amount>=0&&amount<=256,"Invalid reveal count");
            List<Instance> deck=list(actor,Zone.DECK),discard=list(actor,Zone.DISCARD);
            if(deck.size()<amount&&!discard.isEmpty()){
                Collections.shuffle(discard,random);deck.addAll(0,discard);discard.clear();
            }
            List<Instance> cards=new ArrayList<>();for(int i=deck.size()-1;i>=0&&cards.size()<amount;i--)cards.add(deck.get(i));
            reveal(cards,publicly);return cards;
        }
        public void reveal(List<Instance> cards,boolean publicly){reveals.add(new Reveal(publicly?0:actor,cards));}
        public void play(Instance card,Zone from,int times){
            require(times>=1&&times<=10,"Invalid repeat count");inactiveTriggers.remove(card.id);if(from!=Zone.PLAY)rawMove(actor,from,actor,Zone.PLAY,card,false);
            enqueuePlay(actor,card,times);
        }
        public void attack(List<EffectSpec> effects){
            List<Integer> targets=new ArrayList<>(players.keySet());targets.remove(Integer.valueOf(actor));
            for(int i=targets.size()-1;i>=0;i--){int target=targets.get(i);queue.addFirst(()->{
                Event attack=new Event("attack",actor,target,source);
                event(attack,()->sequence(new Context(target,source,attack,"after"),effects));
            });}
        }
        public void cancelAttack(){
            require(event!=null&&event.name.equals("attack")&&timing.equals("before"),"Not in an attack reaction");event.cancelled=true;
        }
        public void delay(int turns,List<EffectSpec> effects,boolean hold){
            require(turns>=1&&turns<=10,"Invalid delay");
            delayed.add(new Delay(actor,player(actor).turns+turns,source,new ArrayList<>(effects),hold,Collections.emptyList(),Zone.HAND));
        }
        public void setAsideUntil(List<Instance> cards,Zone from,int turns,Zone destination,boolean hold){
            require(turns>=1&&turns<=10&&destination!=Zone.TRASH,"Invalid return schedule");
            for(Instance card:cards)rawMove(actor,from,actor,Zone.SET_ASIDE,card,false);
            delayed.add(new Delay(actor,player(actor).turns+turns,source,Collections.emptyList(),hold,new ArrayList<>(cards),destination));
        }
        public void holdUntil(List<Instance> cards,int turns,Zone destination,boolean hold){
            require(turns>=1&&turns<=10&&destination!=Zone.TRASH,"Invalid return schedule");
            delayed.add(new Delay(actor,player(actor).turns+turns,source,Collections.emptyList(),hold,new ArrayList<>(cards),destination));
        }
        public void revealUntil(Filter filter,int matches,int limit,boolean publicly,Consumer<List<Instance>> found,Consumer<List<Instance>> other){
            require(matches>=1&&limit>=matches&&limit<=256,"Invalid reveal-until bounds");
            List<Instance> matching=new ArrayList<>(),rest=new ArrayList<>();
            for(int i=0;i<limit&&matching.size()<matches;i++){
                List<Instance> top=inspectTop(1,publicly);if(top.isEmpty())break;Instance card=top.get(0);
                rawMove(actor,Zone.DECK,actor,Zone.SET_ASIDE,card,false);
                if(filter.accepts(card.card,cost(actor,card.card)))matching.add(card);else rest.add(card);
            }
            queue.addFirst(()->other.accept(rest));queue.addFirst(()->found.accept(matching));
        }
        public void modifyCost(String type,int delta,boolean allPlayers){costChanges.add(new CostChange(allPlayers?0:actor,type,delta));}
        public void extraTurn(int handSize){require(handSize>=0&&handSize<=30,"Invalid hand size");require(extraTurns.size()<32,"Extra turn queue limit");extraTurns.addLast(new Turn(actor,handSize,true));}
    }
}
