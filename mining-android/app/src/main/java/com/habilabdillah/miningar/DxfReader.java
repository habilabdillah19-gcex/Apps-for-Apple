package com.habilabdillah.miningar;

import java.io.*;
import java.util.*;

/** Bounded ASCII DXF importer. Unsupported curves/transforms are skipped rather than approximated. */
final class DxfReader {
    static final int MAX_PAIRS=500000,MAX_VERTICES=100000;
    static final class Pair {
        final int code;final String value;
        Pair(int c,String v){code=c;value=v;}
    }
    static final class Entity {
        final String type; final List<Pair> fields=new ArrayList<>();
        Entity(String t){type=t;}
        String str(int code,String def){for(Pair p:fields)if(p.code==code)return p.value;return def;}
        double num(int code,double def){return Double.parseDouble(str(code,Double.toString(def)));}
        int flags(){return (int)num(70,0);}
        boolean defaultNormal(){return num(210,0)==0&&num(220,0)==0&&num(230,1)==1;}
    }
    static Design read(Reader reader)throws IOException{
        BufferedReader br=new BufferedReader(reader);String a,b;int count=0,units=0,skipped=0;long chars=0;
        boolean entities=false,ended=false,eof=false,headerUnits=false;String section="";
        List<Entity> es=new ArrayList<>();Entity current=null;
        while((a=br.readLine())!=null){
            b=br.readLine();if(b==null)throw new IOException("DXF terpotong");
            chars+=a.length()+b.length();if(chars>20_000_000||++count>MAX_PAIRS||a.length()>64||b.length()>65536)throw new IOException("Batas ukuran DXF terlampaui");
            int code;try{code=Integer.parseInt(a.trim().replace("\uFEFF",""));}catch(NumberFormatException ex){throw new IOException("Bukan DXF ASCII yang valid",ex);}
            b=b.trim();
            if(code==0){
                if(current!=null){es.add(current);current=null;}
                if(b.equals("SECTION")){section="";entities=false;}
                else if(b.equals("ENDSEC")){if(entities)ended=true;entities=false;section="";}
                else if(b.equals("EOF")){eof=true;break;}
                else if(entities)current=new Entity(b);
            }else if(code==2&&section.isEmpty()&&current==null){section=b;entities=b.equals("ENTITIES");}
            else if(section.equals("HEADER")){
                if(code==9)headerUnits=b.equals("$INSUNITS");
                else if(headerUnits&&code==70){try{units=Integer.parseInt(b);}catch(NumberFormatException ex){throw new IOException("INSUNITS tidak valid",ex);}headerUnits=false;}
            }else if(current!=null)current.fields.add(new Pair(code,b));
        }
        if(!ended||!eof)throw new IOException("DXF tidak lengkap: ENTITIES/EOF tidak ditemukan");
        if(units!=0&&units!=6)throw new IOException("DXF bukan satuan meter; konversi dahulu (INSUNITS="+units+")");
        List<Design.StringLine> lines=new ArrayList<>();int vertices=0;
        for(int i=0;i<es.size();i++){
            Entity e=es.get(i);List<Design.Vertex> points=new ArrayList<>();boolean closed=false;
            try{
                if(!e.defaultNormal()){skipped++;continue;}
                switch(e.type){
                    case "LINE":
                        points.add(new Design.Vertex(e.num(10,Double.NaN),e.num(20,Double.NaN),e.num(30,0)));
                        points.add(new Design.Vertex(e.num(11,Double.NaN),e.num(21,Double.NaN),e.num(31,0)));break;
                    case "LWPOLYLINE":
                        closed=(e.flags()&1)!=0;double z=e.num(38,0),x=Double.NaN,y=Double.NaN;boolean curved=false;
                        for(Pair p:e.fields){
                            if(p.code==42&&Double.parseDouble(p.value)!=0)curved=true;
                            if(p.code==10){if(Double.isFinite(x))points.add(new Design.Vertex(x,y,z));x=Double.parseDouble(p.value);y=Double.NaN;}
                            else if(p.code==20)y=Double.parseDouble(p.value);
                        }
                        if(Double.isFinite(x))points.add(new Design.Vertex(x,y,z));
                        if(curved){skipped++;continue;}
                        if(e.num(90,points.size())!=points.size())throw new IllegalArgumentException("Jumlah vertex tidak cocok");
                        break;
                    case "POLYLINE":
                        closed=(e.flags()&1)!=0;boolean unsupported=(e.flags()&(2|4|16|64))!=0;
                        boolean is3d=(e.flags()&8)!=0;boolean seqend=false;
                        while(i+1<es.size()&&es.get(i+1).type.equals("VERTEX")){
                            Entity v=es.get(++i);
                            if(v.num(42,0)!=0||(v.flags()&(1|2|8|16|64|128))!=0)unsupported=true;
                            points.add(new Design.Vertex(v.num(10,Double.NaN),v.num(20,Double.NaN),is3d?v.num(30,0):e.num(30,0)));
                        }
                        if(i+1<es.size()&&es.get(i+1).type.equals("SEQEND")){i++;seqend=true;}
                        if(unsupported||!seqend){skipped++;continue;}break;
                    default:skipped++;continue;
                }
                if(points.size()<2){skipped++;continue;}
                vertices+=points.size();if(vertices>MAX_VERTICES)throw new IOException("Batas vertex terlampaui");
                lines.add(new Design.StringLine(e.str(8,"0"),points,closed));
            }catch(IllegalArgumentException ex){skipped++;}
        }
        try{return new Design(lines,skipped,units);}catch(IllegalArgumentException e){throw new IOException(e.getMessage(),e);}
    }
}
