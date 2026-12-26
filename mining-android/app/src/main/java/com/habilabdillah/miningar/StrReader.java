package com.habilabdillah.miningar;

import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Strict reader for the binary STR variant validated against project inputs. */
final class StrReader {
    static Design read(byte[] bytes)throws IOException {
        if(bytes.length>20*1024*1024)throw new IOException("STR terlalu besar");
        ByteBuffer b=ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN);
        String header=line(b), origin=line(b);
        if(header.isEmpty()||!header.contains(","))throw new IOException("Header STR tidak didukung");
        String[] fields=origin.split(",",-1);
        if(fields.length!=7)throw new IOException("Header origin STR tidak didukung");
        try {for(String f:fields)if(Double.parseDouble(f.trim())!=0)throw new IOException("Offset STR nonzero belum didukung");}
        catch(NumberFormatException e){throw new IOException("Header origin STR tidak valid",e);}
        if(b.remaining()<5)throw new IOException("STR terpotong");
        for(int i=0;i<5;i++)if(b.get()!=0)throw new IOException("Varian STR tidak didukung");
        List<Design.StringLine> lines=new ArrayList<>();
        List<Design.Vertex> points=new ArrayList<>();
        Set<String> labels=new LinkedHashSet<>();
        int id=0,count=0;
        while(b.remaining()>=29){
            int next=b.getInt();double n=b.getDouble(),e=b.getDouble(),z=b.getDouble();
            String label=cstring(b);
            if(next==0){
                if(n!=0||e!=0||z!=0)throw new IOException("Pemisah STR tidak valid");
                if(!points.isEmpty()){append(lines,id,points,labels);points.clear();labels.clear();}
                id=0;
                if(label.equals("END")){
                    if(b.hasRemaining())throw new IOException("Data ekstra setelah END");
                    if(lines.isEmpty())throw new IOException("Tidak ada garis STR");
                    return new Design(lines,0,6);
                }
                if(!label.isEmpty())throw new IOException("Pemisah STR tidak dikenal");
                continue;
            }
            if(next<0||(!label.isEmpty()&&!label.startsWith(",")))throw new IOException("Record STR tidak valid");
            if(id!=0&&next!=id)throw new IOException("String berubah tanpa pemisah");
            if(++count>DxfReader.MAX_VERTICES)throw new IOException("Batas vertex STR terlampaui");
            id=next;
            try{points.add(new Design.Vertex(e,n,z));}catch(IllegalArgumentException ex){throw new IOException("Koordinat STR tidak valid",ex);}
            if(!label.isEmpty()&&!label.substring(1).trim().isEmpty())labels.add(label.substring(1).trim());
        }
        throw new IOException("STR terpotong atau END tidak ditemukan");
    }
    static void append(List<Design.StringLine> lines,int id,List<Design.Vertex> points,Set<String> labels)throws IOException{
        if(points.size()<2)throw new IOException("STR memuat titik tunggal yang belum didukung");
        String layer="String "+id+(labels.size()==1?" · "+labels.iterator().next():labels.size()>1?" · campuran":"");
        // Repeated first vertex already closes a string. Never invent a closing segment.
        lines.add(new Design.StringLine(layer,points,false));
    }
    static String line(ByteBuffer b)throws IOException{
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        while(b.hasRemaining()&&out.size()<8192){
            int v=b.get()&255;
            if(v==13){if(!b.hasRemaining()||b.get()!=10)throw new IOException("Header STR tidak valid");return new String(out.toByteArray(),StandardCharsets.UTF_8);}
            if(v==0||v==10)break;out.write(v);
        }
        throw new IOException("Header STR tidak valid");
    }
    static String cstring(ByteBuffer b)throws IOException{
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        while(b.hasRemaining()&&out.size()<8192){int v=b.get()&255;if(v==0)return new String(out.toByteArray(),StandardCharsets.UTF_8);out.write(v);}
        throw new IOException("Deskripsi STR terpotong");
    }
}
