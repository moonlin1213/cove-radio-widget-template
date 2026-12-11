package org.pocketradio.widget;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

final class Feed {
    static final class Track {
        final String title, url;
        Track(String title, String url) { this.title=title; this.url=url; }
    }
    static boolean https(String s) {
        try { URI u=new URI(s); return "https".equalsIgnoreCase(u.getScheme()) && u.getHost()!=null && u.getUserInfo()==null; }
        catch (Exception invalid) { return false; }
    }
    static List<Track> decode(String body) throws IOException {
        List<Track> tracks=new ArrayList<>();
        try {
            JSONArray a=new JSONArray(body);
            if(a.length()==0 || a.length()>2000) throw new IOException("节目单为空或太长");
            for(int i=0;i<a.length();i++){
                JSONObject t=a.getJSONObject(i);
                String title=t.getString("title").trim(),url=t.getString("url");
                if(title.isEmpty() || !https(url)) throw new IOException("需要标题和 HTTPS 音频地址");
                tracks.add(new Track(title,url));
            }
        } catch(JSONException e){throw new IOException("节目单格式不正确",e);}
        return tracks;
    }
    static List<Track> load(String address) throws IOException {
        if(address.isEmpty()) return Arrays.asList(new Track("Chime",""),new Track("Moon",""));
        if(!https(address)) throw new IOException("需要 HTTPS 节目单");
        HttpURLConnection c=(HttpURLConnection)new URL(address).openConnection();
        c.setConnectTimeout(8000); c.setReadTimeout(12000);
        try {
            if(c.getResponseCode()/100!=2) throw new IOException("无法读取节目单");
            try(InputStream in=c.getInputStream(); ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] b=new byte[8192]; int n;
                while((n=in.read(b))!=-1){
                    if(out.size()+n>1024*1024) throw new IOException("节目单过大");
                    out.write(b,0,n);
                }
                return decode(out.toString(StandardCharsets.UTF_8.name()));
            }
        } finally { c.disconnect(); }
    }
}
