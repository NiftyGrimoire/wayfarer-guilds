package com.wayfarer.guilds.core;
import java.util.*;

/** Data only: an effect key with typed parameters. Control flow lives in registered Java handlers. */
public record EffectSpec(String effect, Map<String,Object> parameters) {
    public EffectSpec {
        if(effect==null||effect.isEmpty()) throw new IllegalArgumentException("Effect name is missing");
        parameters=freeze(parameters);
    }
    private static Map<String,Object> freeze(Map<String,Object> source) {
        Map<String,Object> out=new LinkedHashMap<>();
        for(Map.Entry<String,Object> e:source.entrySet())out.put(e.getKey(),freezeValue(e.getValue()));
        return Collections.unmodifiableMap(out);
    }
    private static Object freezeValue(Object v) {
        if(v instanceof Map) return freeze(Json.object(v,"parameters"));
        if(v instanceof List) {
            List<Object> out=new ArrayList<>();
            for(Object item:Json.array(v,"parameters"))out.add(freezeValue(item));
            return Collections.unmodifiableList(out);
        }
        return v;
    }
    public static EffectSpec from(Object input) {
        Map<String,Object> map=new LinkedHashMap<>(Json.object(input,"effect"));
        String effect=Json.string(map.remove("effect"),"effect");
        return new EffectSpec(effect,map);
    }
    public int number(String key,int fallback) {
        return parameters.containsKey(key)?Json.integer(parameters.get(key),key,-10000,10000):fallback;
    }
    public int positive(String key,int fallback) {
        return parameters.containsKey(key)?Json.integer(parameters.get(key),key,0,1000):fallback;
    }
    public String text(String key,String fallback) {
        return parameters.containsKey(key)?Json.string(parameters.get(key),key):fallback;
    }
    public boolean flag(String key,boolean fallback) {
        Object v=parameters.get(key);if(v==null&&!parameters.containsKey(key))return fallback;
        if(!(v instanceof Boolean))throw new IllegalArgumentException(key+" must be a boolean");return (Boolean)v;
    }
    public List<EffectSpec> effects(String key) {
        if(!parameters.containsKey(key))return Collections.emptyList();
        List<EffectSpec> out=new ArrayList<>();
        for(Object o:Json.array(parameters.get(key),key))out.add(from(o));
        return Collections.unmodifiableList(out);
    }
    public void keys(String... keys) { Json.keys(parameters,keys); }
}
