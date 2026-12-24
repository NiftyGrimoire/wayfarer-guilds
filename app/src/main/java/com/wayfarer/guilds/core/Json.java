package com.wayfarer.guilds.core;

import java.util.*;

/** Small strict JSON reader for bundled rule data. No Android or external dependencies. */
final class Json {
    private final String text;
    private int at;
    private Json(String text) { this.text=text; }
    static Object read(String text) {
        Json p=new Json(text); Object value=p.value(0); p.space();
        if(p.at!=text.length()) throw p.error("Trailing input"); return value;
    }
    private IllegalArgumentException error(String reason) {
        return new IllegalArgumentException(reason+" at character "+at);
    }
    private void space() { while(at<text.length() && " \t\r\n".indexOf(text.charAt(at))>=0) at++; }
    private boolean take(char c) { space(); if(at<text.length() && text.charAt(at)==c){at++;return true;}return false; }
    private void expect(char c) { if(!take(c)) throw error("Expected "+c); }
    private Object value(int depth) {
        if(depth>32) throw error("JSON nesting is too deep");
        space(); if(at>=text.length()) throw error("Unexpected end");
        char c=text.charAt(at);
        if(c=='{') {
            at++; Map<String,Object> map=new LinkedHashMap<>();
            if(take('}')) return map;
            do {
                String key=string(); expect(':');
                if(map.containsKey(key)) throw error("Duplicate key "+key);
                map.put(key,value(depth+1));
            } while(take(','));
            expect('}'); return map;
        }
        if(c=='[') {
            at++; List<Object> list=new ArrayList<>();
            if(take(']')) return list;
            do { list.add(value(depth+1)); } while(take(','));
            expect(']'); return list;
        }
        if(c=='"') return string();
        for(String literal:Arrays.asList("true","false","null")) if(text.startsWith(literal,at)) {
            at+=literal.length(); return literal.equals("null")?null:Boolean.valueOf(literal);
        }
        int start=at; if(c=='-') at++;
        if(at>=text.length()||text.charAt(at)<'0'||text.charAt(at)>'9') throw error("Expected value");
        if(text.charAt(at)=='0') at++;
        else while(at<text.length()&&text.charAt(at)>='0'&&text.charAt(at)<='9') at++;
        try {return Integer.valueOf(text.substring(start,at));}
        catch(NumberFormatException e){throw error("Integer out of range");}
    }
    private String string() {
        expect('"'); StringBuilder out=new StringBuilder();
        while(at<text.length()) {
            char c=text.charAt(at++); if(c=='"') return out.toString();
            if(c<32) throw error("Control character in string");
            if(c!='\\'){out.append(c);continue;}
            if(at==text.length()) throw error("Incomplete escape");
            char e=text.charAt(at++);
            switch(e) {
                case '"': case '\\': case '/': out.append(e);break;
                case 'n':out.append('\n');break;case 'r':out.append('\r');break;
                case 't':out.append('\t');break;case 'b':out.append('\b');break;case 'f':out.append('\f');break;
                case 'u':
                    if(at+4>text.length()) throw error("Incomplete unicode escape");
                    try{out.append((char)Integer.parseInt(text.substring(at,at+4),16));}
                    catch(NumberFormatException x){throw error("Invalid unicode escape");}
                    at+=4;break;
                default:throw error("Invalid escape");
            }
        }
        throw error("Unterminated string");
    }
    static Map<String,Object> object(Object value,String label) {
        if(!(value instanceof Map)) throw new IllegalArgumentException(label+" must be an object");
        @SuppressWarnings("unchecked") Map<String,Object> m=(Map<String,Object>)value; return m;
    }
    static List<Object> array(Object value,String label) {
        if(!(value instanceof List)) throw new IllegalArgumentException(label+" must be an array");
        @SuppressWarnings("unchecked") List<Object> a=(List<Object>)value;return a;
    }
    static String string(Object o,String label) {
        if(!(o instanceof String)||((String)o).isEmpty())throw new IllegalArgumentException(label+" must be a non-empty string");
        return (String)o;
    }
    static int integer(Object o,String label,int low,int high) {
        if(!(o instanceof Integer)||((Integer)o)<low||((Integer)o)>high)
            throw new IllegalArgumentException(label+" must be an integer "+low+".."+high);
        return (Integer)o;
    }
    static void keys(Map<String,Object> m,String... allowed) {
        Set<String> keys=new HashSet<>(Arrays.asList(allowed));
        for(String key:m.keySet()) if(!keys.contains(key)) throw new IllegalArgumentException("Unknown field "+key);
    }
}
