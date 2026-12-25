package com.wayfarer.guilds.core;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;

/** Strict, immutable JSON catalog shared by Android clients and the host. */
public final class CardCatalog {
    private final Map<String,Card> cards;
    private final String fingerprint;
    private CardCatalog(Map<String,Card> cards,String fingerprint){this.cards=Collections.unmodifiableMap(cards);this.fingerprint=fingerprint;}
    public Collection<Card> cards(){return cards.values();}
    public String fingerprint(){return fingerprint;}
    public Card byId(String id){
        Card card=cards.get(id);if(card==null)throw new IllegalArgumentException("Unknown card ID "+id);return card;
    }
    public static CardCatalog load(InputStream input)throws IOException{
        ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buf=new byte[4096];int n;
        while((n=input.read(buf))!=-1){out.write(buf,0,n);if(out.size()>262144)throw new IOException("Card catalog too large");}
        String data=new String(out.toByteArray(),StandardCharsets.UTF_8);
        return parse(data);
    }
    public static CardCatalog parse(String data) {
        Map<String,Object> root=Json.object(Json.read(data),"catalog");
        Json.keys(root,"schemaVersion","catalogId","cards");
        Json.integer(root.get("schemaVersion"),"schemaVersion",1,1);
        Json.string(root.get("catalogId"),"catalogId");
        Map<String,Card> cards=new LinkedHashMap<>();int starters=0,market=0;
        for(Object def:Json.array(root.get("cards"),"cards")){
            Map<String,Object> m=Json.object(def,"card");
            Json.keys(m,"id","name","cost","types","starterCopies","marketCopies","description","play","triggers","score");
            String id=Json.string(m.get("id"),"id"),name=Json.string(m.get("name"),"name");
            if(!id.matches("[a-z][a-z0-9-]{0,63}")||name.length()>80)throw new IllegalArgumentException("Invalid card identity: "+id);
            int cost=Json.integer(m.get("cost"),"cost",0,50);
            int start=Json.integer(m.getOrDefault("starterCopies",0),"starterCopies",0,30);
            int copies=Json.integer(m.getOrDefault("marketCopies",0),"marketCopies",0,80);
            Set<String> types=new LinkedHashSet<>();
            for(Object type:Json.array(m.get("types"),"types")) {
                String t=Json.string(type,"type");
                if(!t.matches("[a-z][a-z0-9-]{0,31}")||!types.add(t))throw new IllegalArgumentException("Invalid or duplicate type "+t);
            }
            if(types.isEmpty()||start+copies==0)throw new IllegalArgumentException("Missing type or copies: "+id);
            String description=Json.string(m.get("description"),"description");
            if(description.length()>500)throw new IllegalArgumentException("Description too long");
            List<EffectSpec> play=specs(m.get("play"));
            List<Card.Trigger> triggers=new ArrayList<>();
            for(Object raw:Json.array(m.getOrDefault("triggers",Collections.emptyList()),"triggers")){
                Map<String,Object> t=Json.object(raw,"trigger");Json.keys(t,"event","timing","zone","scope","optional","effects");
                String event=Json.string(t.get("event"),"event"),timing=Json.string(t.get("timing"),"timing"),zone=Json.string(t.get("zone"),"zone");
                if(!Arrays.asList("play","gain","buy","trash","discard","attack","turnStart","turnEnd").contains(event)
                        ||!Arrays.asList("before","after").contains(timing)||!Arrays.asList("hand","play","discard","deck","setAside","islandMat","nativeMat","trash").contains(zone))
                    throw new IllegalArgumentException("Unknown trigger event, timing, or zone");
                String scope=Json.string(t.getOrDefault("scope",Arrays.asList("attack","turnStart","turnEnd").contains(event)?"any":"self"),"scope");
                if(!scope.equals("any")&&!scope.equals("self"))throw new IllegalArgumentException("Unknown trigger scope");
                Object opt=t.getOrDefault("optional",false);if(!(opt instanceof Boolean))throw new IllegalArgumentException("optional must be boolean");
                triggers.add(new Card.Trigger(event,timing,zone,scope,(Boolean)opt,specs(t.get("effects"))));
            }
            EffectSpec score=m.containsKey("score")?EffectSpec.from(m.get("score")):null;
            if(cards.putIfAbsent(id,new Card(id,name,cost,start,copies,types,description,play,triggers,score))!=null)
                throw new IllegalArgumentException("Duplicate card ID "+id);
            starters+=start;market+=copies;
        }
        if(cards.isEmpty()||cards.size()>128||starters<5||starters>30||market<5||market+starters*4>2048)
            throw new IllegalArgumentException("Invalid catalog size or starting deck");
        return new CardCatalog(cards,hash(data.replace("\r\n","\n")));
    }
    private static List<EffectSpec> specs(Object input){
        List<EffectSpec> result=new ArrayList<>();for(Object e:Json.array(input,"effects"))result.add(EffectSpec.from(e));return result;
    }
    private static String hash(String data){
        try {
            byte[] bytes=MessageDigest.getInstance("SHA-256").digest(data.getBytes(StandardCharsets.UTF_8));
            StringBuilder s=new StringBuilder();for(byte b:bytes)s.append(String.format(Locale.ROOT,"%02x",b&255));return s.toString();
        }catch(NoSuchAlgorithmException e){throw new AssertionError(e);}
    }
}
