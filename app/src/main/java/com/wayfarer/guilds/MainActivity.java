package com.wayfarer.guilds;

import android.app.Activity;
import android.os.Bundle;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.*;
import android.text.InputFilter;
import android.text.InputType;
import com.wayfarer.guilds.core.Card;
import com.wayfarer.guilds.core.CardCatalog;
import java.io.InputStream;
import com.wayfarer.guilds.core.Game;
import com.wayfarer.guilds.net.RoomClient;
import com.wayfarer.guilds.net.RoomServer;
import com.wayfarer.guilds.net.Wire;
import java.net.*;
import java.util.*;

/** Native Android presentation. UI never modifies the rules or another player's hand. */
public final class MainActivity extends Activity {
    private static final int BG=0xFF14272D, PANEL=0xFF203B43, CARD=0xFF2A4850,
            INK=0xFFF5EADA, MUTED=0xFFA7BFC0, GOLD=0xFFEBCB8B, GREEN=0xFFA8D7B7, EDGE=0xFF3F6066;
    private ScrollView scroll;
    private LinearLayout body, roomsList;
    private EditText nameInput, addressInput;
    private TextView discoveryStatus;
    private NsdManager nsd;
    private NsdManager.DiscoveryListener discovery;
    private NsdManager.RegistrationListener registration;
    private final LinkedHashMap<String,NsdServiceInfo> rooms=new LinkedHashMap<>();
    private CardCatalog catalog;
    private RoomServer server;
    private RoomClient client;
    private Game localGame;
    private int localFirst, localSecond, localViewer;
    private boolean localSetupOpen;
    private Game.View state;
    private Game.ChoiceView pendingChoice;
    private final ArrayList<String> pickedIds=new ArrayList<>();
    private String choiceError="";
    private int generation=0;
    private String lastError="";
    private String playerName="Explorer", advertisedAddress="";

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        nsd=(NsdManager)getSystemService(Context.NSD_SERVICE);
        playerName=getPreferences(MODE_PRIVATE).getString("name","Explorer");
        try(InputStream data=getAssets().open("cards.json")) { catalog=CardCatalog.load(data); }
        catch(Exception e) { screen(false);title("Card catalog error","Install a valid build.");notice(e.getMessage());return; }
        home("");
    }

    private int dp(float value) { return Math.round(value*getResources().getDisplayMetrics().density); }
    private GradientDrawable shape(int fill,int line,int radius) {
        GradientDrawable d=new GradientDrawable(); d.setColor(fill); d.setCornerRadius(dp(radius));
        if(line!=0) d.setStroke(dp(1),line);
        return d;
    }
    private TextView text(String value,int sp,int color,boolean bold) {
        TextView v=new TextView(this); v.setText(value); v.setTextSize(sp); v.setTextColor(color);
        if(bold) v.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        return v;
    }
    private void gap(LinearLayout parent,int height) {
        View v=new View(this); parent.addView(v,new LinearLayout.LayoutParams(1,dp(height)));
    }
    private LinearLayout column() {
        LinearLayout l=new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l;
    }
    private LinearLayout row() {
        LinearLayout l=new LinearLayout(this); l.setOrientation(LinearLayout.HORIZONTAL); l.setGravity(Gravity.CENTER_VERTICAL); return l;
    }
    private void add(LinearLayout parent,View child) {
        parent.addView(child,new LinearLayout.LayoutParams(-1,-2));
    }
    private void title(String name,String sub) {
        add(body,text(name,30,INK,true)); gap(body,4); if(!sub.isEmpty()) add(body,text(sub,14,MUTED,false)); gap(body,20);
    }
    private void section(String value) {
        gap(body,20); add(body,text(value,19,INK,true)); gap(body,9);
    }
    private void screen(boolean preserveScroll) {
        int offset=preserveScroll&&scroll!=null?scroll.getScrollY():0;
        ScrollView fresh=new ScrollView(this); fresh.setFillViewport(true); fresh.setBackgroundColor(BG);
        body=column(); body.setPadding(dp(20),dp(20),dp(20),dp(28));
        fresh.addView(body,new ScrollView.LayoutParams(-1,-2));
        fresh.setOnApplyWindowInsetsListener((v,insets)->{
            v.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());
            return insets;
        });
        setContentView(fresh); scroll=fresh; fresh.requestApplyInsets();
        if(offset>0) fresh.post(()->fresh.scrollTo(0,offset));
    }
    private Button button(String value,boolean primary,Runnable click) {
        Button b=new Button(this); b.setText(value); b.setAllCaps(false); b.setTextSize(15);
        b.setTextColor(primary?BG:INK); b.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        b.setBackground(shape(primary?GOLD:PANEL,primary?0:EDGE,12));
        b.setBackgroundTintList(ColorStateList.valueOf(primary?GOLD:PANEL));
        b.setMinHeight(dp(52)); b.setPadding(dp(12),dp(10),dp(12),dp(10));
        b.setOnClickListener(v->click.run()); return b;
    }
    private void actionButton(String value,boolean primary,Runnable click) {
        add(body,button(value,primary,click)); gap(body,9);
    }
    private EditText input(String value,String hint,boolean name) {
        EditText e=new EditText(this); e.setSingleLine(true); e.setText(value); e.setHint(hint);
        e.setTextSize(16); e.setTextColor(INK); e.setHintTextColor(MUTED); e.setPadding(dp(14),dp(13),dp(14),dp(13));
        e.setBackground(shape(PANEL,EDGE,12)); e.setInputType(InputType.TYPE_CLASS_TEXT|
                (name?InputType.TYPE_TEXT_FLAG_CAP_WORDS:InputType.TYPE_TEXT_VARIATION_URI));
        e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(name?24:256)});
        return e;
    }
    private LinearLayout panel(LinearLayout parent) {
        LinearLayout l=column(); l.setBackground(shape(PANEL,EDGE,14)); l.setPadding(dp(14),dp(14),dp(14),dp(14)); add(parent,l); return l;
    }
    private void notice(String value) {
        if(value==null||value.isEmpty()) return;
        LinearLayout p=panel(body); add(p,text(value,14,GREEN,false)); gap(body,14);
    }
    private boolean updateName() {
        String name=nameInput.getText().toString().trim();
        if(name.isEmpty()) { nameInput.setError("Enter a player name"); return false; }
        playerName=name; getPreferences(MODE_PRIVATE).edit().putString("name",name).apply(); return true;
    }

    private void home(String message) {
        screen(false);
        localSetupOpen=false;
        title("Wayfarer Guilds","Dominion base game, Intrigue, and Seaside — LAN and one-phone play");
        notice(message);
        add(body,text("Your player name",15,MUTED,true)); gap(body,7);
        nameInput=input(playerName,"Name",true); add(body,nameInput); gap(body,18);
        actionButton("Host a game",true,()->{if(updateName()) startHost();});
        actionButton("Join a game",false,()->{if(updateName()) joinScreen();});
        actionButton("Two players on this phone",false,this::localSetup);
        gap(body,15);
        LinearLayout p=panel(body); add(p,text("2–4 players",18,INK,true)); gap(p,8);
        add(p,text("Connect phones to the same Wi-Fi or hotspot for LAN play, or pass one phone between two players in local hotseat mode. No online account or cloud server is needed.",15,MUTED,false));
        section("How to play");
        add(body,text("You start with 7 Coppers and 3 Estates. Play Action cards using actions, play Treasures for coins, then buy cards from the shared supply using buys. Cards you buy are discarded and join your deck. The game ends after a turn in which the Province pile becomes empty or any three supply piles are empty; the highest victory point total wins.",15,MUTED,false));
        gap(body,12);
        add(body,text("Includes the Dominion base game, Intrigue 2nd Edition, and Seaside 2nd Edition card sets. Unofficial fan prototype; not affiliated with or endorsed by Rio Grande Games.",12,MUTED,false));
    }
    private void localSetup() {
        screen(false);
        localSetupOpen=true;
        title("Two players on one phone","Pass the phone between turns and choices. Each hand is hidden until its owner continues.");
        add(body,text("Player 1 name",15,MUTED,true)); gap(body,7);
        String suggested=nameInput!=null&&!nameInput.getText().toString().trim().isEmpty()
                ?nameInput.getText().toString().trim():playerName;
        EditText first=input(suggested,"Player 1",true); add(body,first); gap(body,14);
        add(body,text("Player 2 name",15,MUTED,true)); gap(body,7);
        EditText second=input("Player 2","Player 2",true); add(body,second); gap(body,18);
        actionButton("Start local game",true,()->{
            String p1=first.getText().toString().trim(),p2=second.getText().toString().trim();
            if(p1.isEmpty()){first.setError("Enter Player 1's name");return;}
            if(p2.isEmpty()){second.setError("Enter Player 2's name");return;}
            startLocalGame(p1,p2);
        });
        gap(body,6);
        LinearLayout p=panel(body); add(p,text("Hotseat rules",16,INK,true)); gap(p,6);
        add(p,text("The active player plays actions, buys cards, and ends the turn. If an opponent must make a reaction or attack choice, the phone is passed to them and then back. The final score is shown when the game ends.",14,MUTED,false));
        gap(body,14);
        actionButton("Back",false,()->{cleanup();home("");});
    }
    private void startLocalGame(String first,String second) {
        cleanup();
        localGame=new Game(catalog);
        localFirst=localGame.join(first,true);
        localSecond=localGame.join(second,false);
        localGame.start(localFirst);
        localViewer=localFirst;
        pendingChoice=null;pickedIds.clear();choiceError="";
        showPassScreen(localFirst);
    }
    private void syncLocalView() {
        if(localGame==null)return;
        Game.View base=localGame.view(localViewer);
        if(base.phase()!=Game.Phase.PLAYING){
            pendingChoice=null;pickedIds.clear();choiceError="";
            state=base;
            renderState(false);
            return;
        }
        int choiceOwner=0;
        for(int id:new int[]{localFirst,localSecond}) {
            if(localGame.view(id).choice()!=null){choiceOwner=id;break;}
        }
        int required=choiceOwner!=0?choiceOwner:localGame.view(localFirst).turn();
        if(required!=localViewer){
            showPassScreen(required);
            return;
        }
        Game.View next=localGame.view(localViewer);
        boolean newChoice=next.choice()!=null&&(state==null||state.choice()==null||state.choice().id()!=next.choice().id());
        boolean preserve=!newChoice&&state!=null&&state.phase()==next.phase()&&state.turn()==next.turn();
        state=next;
        renderState(preserve);
    }
    private void showPassScreen(int nextViewer) {
        if(localGame==null)return;
        state=null;pendingChoice=null;pickedIds.clear();choiceError="";
        Game.View next=localGame.view(nextViewer);
        String name=nameFor(next,nextViewer);
        boolean needsChoice=next.choice()!=null;
        screen(false);
        title("Pass the phone","Hand the phone to "+name+".");
        LinearLayout p=panel(body);
        add(p,text(name,26,INK,true)); gap(p,8);
        add(p,text(needsChoice?"It is time to resolve a choice.":next.turn()==nextViewer?"It is your turn.":"Continue the game.",15,MUTED,false));
        gap(body,18);
        actionButton("I'm "+name+" — Continue",true,()->{
            if(localGame==null)return;
            localViewer=nextViewer;
            pendingChoice=null;pickedIds.clear();choiceError="";
            state=localGame.view(localViewer);
            renderState(false);
        });
        actionButton("Leave local game",false,this::confirmExit);
    }
    private void localError(String reason) {
        String value=reason==null||reason.isEmpty()?"Action failed.":reason;
        Toast.makeText(this,value,Toast.LENGTH_LONG).show();
        if(localGame!=null){
            state=localGame.view(localViewer);
            renderState(true);
        }
    }
    private void waiting(String message) {
        screen(false); title("Connecting",message);
        actionButton("Cancel",false,()->{cleanup();home("");});
    }
    private void joinScreen() {
        screen(false); title("Find a room","Discover other games on your local network.");
        discoveryStatus=text("Searching…",14,MUTED,false); add(body,discoveryStatus); gap(body,10);
        roomsList=column(); add(body,roomsList);
        section("Join by address");
        add(body,text("Enter the address and port shown on the host's phone.",14,MUTED,false)); gap(body,8);
        addressInput=input("","192.168.1.24:47281",false); add(body,addressInput); gap(body,12);
        actionButton("Connect",true,()->{
            try {
                Endpoint ep=endpoint(addressInput.getText().toString());
                startJoin(ep.host,ep.port);
            } catch(IllegalArgumentException e) { addressInput.setError(e.getMessage()); }
        });
        actionButton("Back",false,()->{cleanup();home("");});
        startDiscovery();
    }
    private static final class Endpoint {
        final String host; final int port;
        Endpoint(String host,int port){this.host=host;this.port=port;}
    }
    private Endpoint endpoint(String raw) {
        String s=raw.trim(); if(s.isEmpty()) throw new IllegalArgumentException("Enter the host address.");
        String host=s; int port=Wire.DEFAULT_PORT;
        if(s.startsWith("[")) {
            int end=s.indexOf(']'); if(end<0) throw new IllegalArgumentException("Invalid address.");
            host=s.substring(1,end); if(end+1<s.length()) {
                if(s.charAt(end+1)!=':') throw new IllegalArgumentException("Invalid address.");
                port=parsePort(s.substring(end+2));
            }
        } else if(s.indexOf(':')>=0 && s.indexOf(':')==s.lastIndexOf(':')) {
            int colon=s.indexOf(':'); host=s.substring(0,colon); port=parsePort(s.substring(colon+1));
        }
        if(host.isEmpty()||host.contains(" ")||host.contains("/")) throw new IllegalArgumentException("Invalid host.");
        return new Endpoint(host,port);
    }
    private int parsePort(String s) {
        try {int p=Integer.parseInt(s); if(p<1||p>65535) throw new NumberFormatException(); return p;}
        catch(NumberFormatException e) {throw new IllegalArgumentException("Enter a port from 1–65535.");}
    }

    private void startHost() {
        cleanup(); final int id=generation; waiting("Opening the room…");
        new Thread(()->{
            try {
                RoomServer opened=new RoomServer(catalog);
                String address=localAddress(opened.port());
                runOnUiThread(()->{
                    if(id!=generation){opened.close();return;}
                    server=opened; advertisedAddress=address;
                    connect(id,InetAddress.getLoopbackAddress(),opened.port(),opened.hostToken());
                });
            } catch(Exception e) {runOnUiThread(()->{if(id==generation){cleanup();home("Could not open the room. "+e.getMessage());}});}
        },"open-room").start();
    }
    private void startJoin(String host,int port) {
        cleanup(); final int id=generation; waiting("Connecting to "+host+":"+port+"…");
        new Thread(()->{
            try {InetAddress ip=InetAddress.getByName(host); runOnUiThread(()->{
                if(id==generation) connect(id,ip,port,"");
            });} catch(Exception e) {runOnUiThread(()->{
                if(id==generation){cleanup();home("Could not find the host. Check the address and Wi-Fi.");}
            });}
        },"resolve-room").start();
    }
    private void connect(int id,InetAddress address,int port,String token) {
        client=new RoomClient(catalog,new RoomClient.Listener() {
            @Override public void onState(Game.View next) {runOnUiThread(()->{
                if(id!=generation)return;
                boolean newChoice=next.choice()!=null&&(state==null||state.choice()==null||state.choice().id()!=next.choice().id());
                boolean preserve=!newChoice&&state!=null && state.phase()==next.phase() && state.turn()==next.turn();
                boolean first=state==null; state=next;
                if(first&&server!=null) advertise();
                if(state.phase()!=Game.Phase.LOBBY) stopAdvertising();
                renderState(preserve);
            });}
            @Override public void onError(String reason) {runOnUiThread(()->{
                if(id!=generation)return; lastError=reason; Toast.makeText(MainActivity.this,reason,Toast.LENGTH_LONG).show();
            });}
            @Override public void onClosed(String reason) {runOnUiThread(()->{
                if(id!=generation)return;
                String why=state==null&&!lastError.isEmpty()?lastError:reason;
                cleanup();home(why);
            });}
        });
        client.connect(address,port,playerName,token);
    }
    private static String localAddress(int port) {
        try {
            ArrayList<String> good=new ArrayList<>(), fallback=new ArrayList<>();
            for(NetworkInterface ni:Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if(!ni.isUp()||ni.isLoopback())continue;
                for(InetAddress address:Collections.list(ni.getInetAddresses())) {
                    if(!(address instanceof Inet4Address)||address.isLoopbackAddress()||address.isLinkLocalAddress())continue;
                    String value=address.getHostAddress()+":"+port;
                    String n=ni.getName().toLowerCase(Locale.ROOT);
                    if(n.contains("wlan")||n.contains("eth")||n.contains("ap")||n.contains("wifi"))good.add(value);
                    else if(address.isSiteLocalAddress())fallback.add(value);
                }
            }
            if(!good.isEmpty())return String.join("  •  ",good);
            if(!fallback.isEmpty())return String.join("  •  ",fallback);
        } catch(Exception ignored) {}
        return "Port "+port+" (connect to a Wi-Fi network for the IP address)";
    }

    private void advertise() {
        if(nsd==null||server==null||registration!=null)return;
        NsdServiceInfo info=new NsdServiceInfo(); info.setServiceName("Wayfarer / "+playerName);
        info.setServiceType(Wire.SERVICE); info.setPort(server.port());
        final int id=generation;
        registration=new NsdManager.RegistrationListener() {
            public void onServiceRegistered(NsdServiceInfo serviceInfo) {}
            public void onRegistrationFailed(NsdServiceInfo serviceInfo,int errorCode) {runOnUiThread(()->{
                if(id==generation) Toast.makeText(MainActivity.this,"Automatic discovery unavailable. Share the host address instead.",Toast.LENGTH_LONG).show();
            });}
            public void onServiceUnregistered(NsdServiceInfo serviceInfo) {}
            public void onUnregistrationFailed(NsdServiceInfo serviceInfo,int errorCode) {}
        };
        try {nsd.registerService(info,NsdManager.PROTOCOL_DNS_SD,registration);}
        catch(RuntimeException e) {registration=null;}
    }
    private void stopAdvertising() {
        if(nsd!=null&&registration!=null) {try{nsd.unregisterService(registration);}catch(RuntimeException ignored){} registration=null;}
    }
    private void startDiscovery() {
        rooms.clear(); final int id=generation;
        if(nsd==null){discoveryStatus.setText("Automatic discovery unavailable. Use the host address.");return;}
        discovery=new NsdManager.DiscoveryListener() {
            public void onDiscoveryStarted(String serviceType) {}
            public void onServiceFound(NsdServiceInfo service) {runOnUiThread(()->{
                if(id!=generation||discovery!=this)return;
                rooms.put(service.getServiceName(),service); renderRooms();
            });}
            public void onServiceLost(NsdServiceInfo service) {runOnUiThread(()->{
                if(id!=generation||discovery!=this)return;
                rooms.remove(service.getServiceName()); renderRooms();
            });}
            public void onDiscoveryStopped(String serviceType) {}
            public void onStartDiscoveryFailed(String serviceType,int errorCode) {runOnUiThread(()->{
                if(id==generation&&discovery==this)discoveryStatus.setText("Discovery unavailable. Enter the host address.");
            });}
            public void onStopDiscoveryFailed(String serviceType,int errorCode) {}
        };
        try {nsd.discoverServices(Wire.SERVICE,NsdManager.PROTOCOL_DNS_SD,discovery);}
        catch(RuntimeException e) {discoveryStatus.setText("Discovery unavailable. Enter the host address.");}
    }
    private void renderRooms() {
        roomsList.removeAllViews(); discoveryStatus.setText(rooms.isEmpty()?"Searching for nearby hosts…":rooms.size()+" room(s) available");
        for(NsdServiceInfo service:rooms.values()) {
            Button b=button(service.getServiceName(),false,()->resolve(service)); add(roomsList,b); gap(roomsList,8);
        }
    }
    private void resolve(NsdServiceInfo service) {
        cleanup(); final int id=generation; waiting("Resolving "+service.getServiceName()+"…");
        try {
            nsd.resolveService(service,new NsdManager.ResolveListener(){
                public void onResolveFailed(NsdServiceInfo s,int error) {runOnUiThread(()->{
                    if(id==generation){cleanup();home("Could not resolve the room. Try joining by address.");}
                });}
                public void onServiceResolved(NsdServiceInfo s) {runOnUiThread(()->{
                    if(id!=generation)return;
                    InetAddress address=s.getHost();
                    if(address==null){cleanup();home("Could not resolve the host address.");}
                    else connect(id,address,s.getPort(),"");
                });}
            });
        } catch(RuntimeException e){cleanup();home("Room discovery failed. Try joining by address.");}
    }
    private void stopDiscovery() {
        if(nsd!=null&&discovery!=null){try{nsd.stopServiceDiscovery(discovery);}catch(RuntimeException ignored){} discovery=null;}
        rooms.clear(); roomsList=null; discoveryStatus=null;
    }

    private void renderState(boolean preserve) {
        if(state==null)return;
        Game.View v=state; screen(preserve);
        if(v.phase()==Game.Phase.LOBBY){lobby(v);return;}
        if(v.phase()==Game.Phase.FINISHED||v.phase()==Game.Phase.ABORTED){
            title(v.phase()==Game.Phase.FINISHED?"Game complete":"Game ended",v.message());
            scoreboard(v); gap(body,16); actionButton("Return to main menu",true,()->{cleanup();home("");});return;
        }
        boolean active=v.turn()==v.you();
        boolean canAct=active&&!v.busy();
        if(v.choice()==null){pendingChoice=null;pickedIds.clear();choiceError="";}
        title("Round "+v.round(),active?(v.busy()?"Waiting for a choice to resolve":"Your turn"):nameFor(v,v.turn())+"'s turn");
        scoreboard(v);
        gap(body,12);
        LinearLayout stats=row();
        stat(stats,"COINS",String.valueOf(v.coins()),GOLD);
        stat(stats,"ACTIONS",String.valueOf(v.actions()),GREEN);
        stat(stats,"BUYS",String.valueOf(v.buys()),INK);
        add(body,stats);
        gap(body,8); add(body,text(v.message(),13,MUTED,false));
        if(v.busy()&&v.choice()==null){gap(body,6);add(body,text("Waiting for another player to choose…",13,GREEN,false));}
        else if(canAct){
            String hint=v.turnPhase()==Game.TurnPhase.ACTION
                    ? "Action phase: play Actions. Play a Treasure or buy a card to move to the Buy phase."
                    : v.bought()
                    ? "Buy phase: no more Treasures or Actions this turn. Finish buying or end your turn."
                    : "Buy phase: play any number of Treasures, then buy cards. Buying ends Treasure play.";
            gap(body,6);add(body,text(hint,13,MUTED,false));
        }
        if(v.choice()!=null) renderChoice(v);
        section("Your hand");
        if(v.hand().isEmpty()) add(body,text("No cards in hand.",14,MUTED,false));
        else handGrid(v.hand(),canAct,v);
        section("Supply");
        add(body,text(canAct?"Buy cards with your coins and buys.":"Shared supply",13,MUTED,false)); gap(body,9);
        marketGrid(v.market(),canAct,v);
        if(!v.played().isEmpty()){
            section("In play");
            StringJoiner sj=new StringJoiner(" · ");for(Card c:v.played())sj.add(c.title); add(body,text(sj.toString(),14,MUTED,false));
        }
        gap(body,18);
        if(active){
            Button end=button("End turn",canAct,()->send("END",v.revision(),0));
            end.setEnabled(canAct);end.setAlpha(canAct?1f:.45f);add(body,end);gap(body,9);
        }
        actionButton("Leave game",false,this::confirmExit);
    }
    private void renderChoice(Game.View v) {
        Game.ChoiceView ch=v.choice();
        if(pendingChoice==null||pendingChoice.id()!=ch.id()) {
            pendingChoice=ch; pickedIds.clear(); choiceError="";
        }
        section("Choose");
        LinearLayout p=panel(body);
        add(p,text(ch.prompt(),16,INK,true)); gap(p,8);
        boolean immediate=ch.min()==1&&ch.max()==1;
        for(Game.ChoiceOption option:ch.options()) {
            int position=pickedIds.indexOf(option.id());
            String label=option.label();
            if(!immediate&&ch.ordered()&&position>=0) label=(position+1)+". "+label;
            boolean selected=position>=0;
            Button b=button(label,selected,()->toggleChoice(v,ch,option.id()));
            add(p,b); gap(p,6);
        }
        if(!immediate) {
            gap(p,4);
            Button confirm=button(ch.ordered()?"Confirm order":"Confirm selection",true,()->submitChoice(v,ch));
            boolean ok=pickedIds.size()>=ch.min()&&pickedIds.size()<=ch.max();
            confirm.setEnabled(ok); confirm.setAlpha(ok?1f:.4f); add(p,confirm); gap(p,6);
            add(p,text("Selected "+pickedIds.size()+" of "+ch.max()+(ch.min()>0?" (at least "+ch.min()+")":""),13,MUTED,false));
            if(!choiceError.isEmpty()) add(p,text(choiceError,13,GREEN,false));
        }
        gap(body,14);
    }
    private void toggleChoice(Game.View v,Game.ChoiceView ch,String optionId) {
        if(ch.min()==1&&ch.max()==1) {
            sendChoice(v.revision(),ch.id(),Collections.singletonList(optionId));
            return;
        }
        choiceError="";
        if(pickedIds.contains(optionId)) pickedIds.remove(optionId);
        else if(pickedIds.size()<ch.max()) pickedIds.add(optionId);
        else if(ch.max()==1){pickedIds.clear();pickedIds.add(optionId);}
        else choiceError="Select at most "+ch.max()+" option(s).";
        renderState(true);
    }
    private void submitChoice(Game.View v,Game.ChoiceView ch) {
        if(pickedIds.size()<ch.min()) {choiceError="Select at least "+ch.min()+" option(s).";renderState(true);return;}
        if(pickedIds.size()>ch.max()) {choiceError="Select at most "+ch.max()+" option(s).";renderState(true);return;}
        sendChoice(v.revision(),ch.id(),new ArrayList<>(pickedIds));
    }
    private void sendChoice(long revision,long choiceId,List<String> selected) {
        if(localGame!=null) {
            try {
                if(revision!=localGame.revision())throw new IllegalArgumentException("The board changed. Try again.");
                localGame.choose(localViewer,choiceId,selected);
                syncLocalView();
            } catch(IllegalArgumentException e) { localError(e.getMessage()); }
            return;
        }
        if(client!=null)client.choice(revision,choiceId,selected);
    }
    private void lobby(Game.View v) {
        title("Game lobby",v.players().size()+" / "+Game.MAX_PLAYERS+" players connected");
        if(server!=null) {
            LinearLayout p=panel(body);add(p,text("Host address",14,MUTED,true));gap(p,6);
            TextView address=text(advertisedAddress,19,GOLD,true);address.setTextIsSelectable(true);add(p,address);
            gap(p,7); add(p,text("Other players can discover this room or enter this address manually.",13,MUTED,false)); gap(body,16);
        }
        scoreboard(v); gap(body,15);
        if(isHost(v)){
            Button b=button("Start game",true,()->send("START",v.revision(),0));
            b.setEnabled(v.players().size()>=Game.MIN_PLAYERS);b.setAlpha(b.isEnabled()?1f:0.4f);add(body,b);gap(body,8);
            if(!b.isEnabled())add(body,text("Waiting for at least one more player.",14,MUTED,false));
        }else add(body,text("Waiting for the host to start the game.",15,MUTED,false));
        gap(body,20); actionButton("Leave room",false,()->{cleanup();home("");});
    }
    private boolean isHost(Game.View v) {for(Game.PlayerView p:v.players())if(p.id()==v.you())return p.host();return false;}
    private String nameFor(Game.View v,int id) {for(Game.PlayerView p:v.players())if(p.id()==id)return p.name();return "Player";}
    private void scoreboard(Game.View v) {
        add(body,text("PLAYERS",12,MUTED,true));gap(body,6);
        for(Game.PlayerView p:v.players()){
            LinearLayout r=row();r.setBackground(shape(p.id()==v.turn()?CARD:PANEL,p.id()==v.turn()?GOLD:EDGE,12));
            r.setPadding(dp(12),dp(11),dp(12),dp(11));
            LinearLayout left=column();
            add(left,text(p.name()+(p.id()==v.you()?" (you)":"")+(p.host()?" · Host":""),15,INK,true));
            if(v.phase()!=Game.Phase.LOBBY)add(left,text("Deck "+p.deck()+"   Hand "+p.hand()+"   Discard "+p.discard(),12,MUTED,false));
            r.addView(left,new LinearLayout.LayoutParams(0,-2,1f));
            if(v.phase()!=Game.Phase.LOBBY)addScore(r,p.victoryPoints()+" VP");
            add(body,r);gap(body,5);
        }
    }
    private void addScore(LinearLayout r,String value){TextView t=text(value,18,GOLD,true);t.setGravity(Gravity.END);r.addView(t,new LinearLayout.LayoutParams(-2,-2));}
    private void stat(LinearLayout row,String name,String value,int color) {
        LinearLayout p=column();p.setBackground(shape(PANEL,EDGE,12));p.setPadding(dp(10),dp(10),dp(10),dp(10));
        add(p,text(name,10,MUTED,true));gap(p,4);add(p,text(value,22,color,true));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.setMargins(0,0,dp(6),0);row.addView(p,lp);
    }
    private LinearLayout cardTile(Card c,String top) {
        LinearLayout tile=column();tile.setBackground(shape(CARD,EDGE,12));tile.setPadding(dp(12),dp(12),dp(12),dp(12));
        add(tile,text(top,11,GOLD,true));gap(tile,7);
        TextView name=text(c.title,17,INK,true);name.setMinHeight(dp(44));add(tile,name);
        TextView effect=text(c.effect,13,MUTED,false);effect.setMinHeight(dp(38));add(tile,effect);gap(tile,9);
        return tile;
    }
    private void handGrid(List<Card> cards,boolean canAct,Game.View v) {
        for(int i=0;i<cards.size();i+=2){
            LinearLayout r=row();r.setGravity(Gravity.TOP);add(body,r);
            for(int j=i;j<Math.min(i+2,cards.size());j++){
                final int index=j;Card c=cards.get(j);
                boolean playable=c.types.contains("action")||c.types.contains("treasure");
                boolean enabled=canAct&&playable;
                if(enabled&&c.types.contains("action")) enabled=v.turnPhase()==Game.TurnPhase.ACTION&&v.actions()>0;
                else if(enabled) enabled=!v.bought();
                LinearLayout tile=cardTile(c,String.join(" · ",c.types).toUpperCase(Locale.ROOT)+" · IN HAND");
                Button b=button(playable?"Play":"Cannot play",enabled,()->send("PLAY",v.revision(),index));
                b.setEnabled(enabled);b.setAlpha(enabled?1f:.45f);add(tile,b);
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1f);lp.setMargins(0,0,dp(6),dp(8));r.addView(tile,lp);
            }
            if(i+1==cards.size())r.addView(new View(this),new LinearLayout.LayoutParams(0,1,1f));
        }
    }
    private void marketGrid(List<Game.Pile> piles,boolean canAct,Game.View v) {
        if(piles.isEmpty()){add(body,text("The supply is empty.",14,MUTED,false));return;}
        for(int i=0;i<piles.size();i+=2){
            LinearLayout r=row();r.setGravity(Gravity.TOP);add(body,r);
            for(int j=i;j<Math.min(i+2,piles.size());j++){
                final int index=j;Game.Pile pile=piles.get(j);Card c=pile.card();
                boolean enabled=canAct&&pile.remaining()>0&&v.buys()>0&&v.coins()>=c.cost;
                LinearLayout tile=cardTile(c,c.cost+" COINS · "+pile.remaining()+" LEFT");
                Button b=button("Buy",enabled,()->send("BUY",v.revision(),index));
                b.setEnabled(enabled);b.setAlpha(enabled?1f:.45f);add(tile,b);
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1f);lp.setMargins(0,0,dp(6),dp(8));r.addView(tile,lp);
            }
            if(i+1==piles.size())r.addView(new View(this),new LinearLayout.LayoutParams(0,1,1f));
        }
    }
    private void send(String command,long revision,int index) {
        if(localGame!=null) {
            try {
                if(revision!=localGame.revision())throw new IllegalArgumentException("The board changed. Try again.");
                switch(command) {
                    case "START": localGame.start(localViewer); break;
                    case "PLAY": localGame.play(localViewer,index); break;
                    case "BUY": localGame.buy(localViewer,index); break;
                    case "END": localGame.endTurn(localViewer); break;
                    default: throw new IllegalArgumentException("Unrecognized action.");
                }
                syncLocalView();
            } catch(IllegalArgumentException e) { localError(e.getMessage()); }
            return;
        }
        if(client!=null)client.action(command,revision,index);
    }
    private void confirmExit() {
        new android.app.AlertDialog.Builder(this).setTitle("Leave game?")
                .setMessage("Leaving during play ends the current game.")
                .setNegativeButton("Stay",null).setPositiveButton("Leave",(d,w)->{cleanup();home("");}).show();
    }
    private void cleanup() {
        generation++;stopDiscovery();stopAdvertising();state=null;lastError="";
        pendingChoice=null;pickedIds.clear();choiceError="";
        localGame=null;localFirst=0;localSecond=0;localViewer=0;localSetupOpen=false;
        if(client!=null){client.close();client=null;}
        RoomServer old=server;server=null;
        if(old!=null)new Thread(old::close,"close-room").start();
    }
    @Override public void onBackPressed(){
        if(localGame!=null&&localGame.phase()==Game.Phase.PLAYING)confirmExit();
        else if(localSetupOpen){cleanup();home("");}
        else if(state!=null&&state.phase()==Game.Phase.PLAYING)confirmExit();
        else if(client!=null||discovery!=null||server!=null||localGame!=null){cleanup();home("");}
        else super.onBackPressed();
    }
    @Override protected void onDestroy(){cleanup();super.onDestroy();}
}
