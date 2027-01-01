package com.paperscan.android;

import java.util.Locale;
import java.util.regex.*;

final class FolderOrder {
    private static final Pattern PARTS=Pattern.compile("[0-9]+|[^0-9]+");
    static boolean accept(String name){
        if(name==null||name.startsWith("."))return false;
        String lower=name.toLowerCase(Locale.ROOT);
        return lower.endsWith(".jpg")||lower.endsWith(".jpeg")||lower.endsWith(".png");
    }
    static boolean pdf(String name){
        return name!=null&&!name.startsWith(".")&&name.toLowerCase(Locale.ROOT).endsWith(".pdf");
    }
    static String partTitle(String title,int start,int count){
        return count<=20?title:title+" (pages "+(start+1)+"–"+Math.min(count,start+20)+")";
    }
    static int compare(String a,String b){
        Matcher x=PARTS.matcher(a),y=PARTS.matcher(b);
        while(x.find()){
            if(!y.find())return 1;
            String p=x.group(),q=y.group();
            if(p.matches("[0-9]+")!=q.matches("[0-9]+"))return p.matches("[0-9]+")?-1:1;
            if(p.matches("[0-9]+")&&q.matches("[0-9]+")){
                p=p.replaceFirst("^0+(?!$)","");
                q=q.replaceFirst("^0+(?!$)","");
                if(p.length()!=q.length())return Integer.compare(p.length(),q.length());
            }
            int result=p.compareToIgnoreCase(q);
            if(result!=0)return result;
        }
        return y.find()?-1:a.compareTo(b);
    }
}
