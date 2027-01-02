package com.habilabdillah.geoar;

import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import java.util.*;

/** Personal journal in a SQLite file inside the app. Nothing leaves the device. Call it from the disk thread only. */
final class JournalStore extends SQLiteOpenHelper {
    static final class Place {
        final long id,first,last;final String name;final RouteGeometry.Point point;final int visits;
        Place(long id,String name,RouteGeometry.Point point,long first,long last,int visits){this.id=id;this.name=name;this.point=point;this.first=first;this.last=last;this.visits=visits;}
    }
    /** A finished or stopped trip on its way into the journal. */
    static final class Trip {
        final Network.Place destination;final long started,ended,seconds;final double metres;final boolean walking,arrived;
        Trip(Network.Place destination,long started,long ended,long seconds,double metres,boolean walking,boolean arrived){
            this.destination=destination;this.started=started;this.ended=ended;this.seconds=seconds;this.metres=metres;this.walking=walking;this.arrived=arrived;}
    }
    static final class Summary {
        double walked,week;int trips,monthPlaces;final List<Place> places=new ArrayList<>();
    }
    JournalStore(Context c){super(c,"journal.db",null,1);}
    @Override public void onCreate(SQLiteDatabase db){
        db.execSQL("CREATE TABLE places(id INTEGER PRIMARY KEY AUTOINCREMENT,name TEXT NOT NULL,lat REAL NOT NULL,lon REAL NOT NULL,first_at INTEGER NOT NULL,last_at INTEGER NOT NULL,visits INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE trips(id INTEGER PRIMARY KEY AUTOINCREMENT,place_id INTEGER,started_at INTEGER NOT NULL,ended_at INTEGER NOT NULL,seconds INTEGER NOT NULL,metres REAL NOT NULL,walking INTEGER NOT NULL,arrived INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX trips_ended ON trips(ended_at)");
    }
    @Override public void onUpgrade(SQLiteDatabase db,int from,int to){}
    /** Returns the text for the arrival card: a new place with its number, or a return visit. Empty for a trip that was stopped. */
    String add(Trip t){
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
        try{
            String result="";long id=-1;
            if(t.arrived){
                List<Place> known=places(db);List<RouteGeometry.Point> points=new ArrayList<>();for(Place p:known)points.add(p.point);
                int same=JournalMath.same(points,t.destination.point);ContentValues v=new ContentValues();v.put("last_at",t.ended);
                if(same>=0){Place p=known.get(same);id=p.id;v.put("visits",p.visits+1);db.update("places",v,"id=?",new String[]{""+id});result="Kunjungan ke-"+(p.visits+1);}
                else{v.put("name",t.destination.name);v.put("lat",t.destination.point.lat);v.put("lon",t.destination.point.lon);v.put("first_at",t.ended);v.put("visits",1);
                    id=db.insertOrThrow("places",null,v);result="Tempat ke-"+(known.size()+1)+" yang ditemukan";}
            }
            ContentValues v=new ContentValues();if(id>=0)v.put("place_id",id);
            v.put("started_at",t.started);v.put("ended_at",t.ended);v.put("seconds",t.seconds);v.put("metres",t.metres);v.put("walking",t.walking?1:0);v.put("arrived",t.arrived?1:0);
            db.insertOrThrow("trips",null,v);db.setTransactionSuccessful();return result;
        }finally{db.endTransaction();}
    }
    private static List<Place> places(SQLiteDatabase db){
        List<Place> out=new ArrayList<>();
        try(Cursor c=db.rawQuery("SELECT id,name,lat,lon,first_at,last_at,visits FROM places ORDER BY last_at DESC,id DESC",null)){
            while(c.moveToNext())out.add(new Place(c.getLong(0),c.getString(1),new RouteGeometry.Point(c.getDouble(2),c.getDouble(3)),c.getLong(4),c.getLong(5),c.getInt(6)));
        }
        return out;
    }
    private static double number(SQLiteDatabase db,String sql,String... args){
        try(Cursor c=db.rawQuery(sql,args)){return c.moveToFirst()?c.getDouble(0):0;}
    }
    Summary summary(long now,TimeZone zone){
        SQLiteDatabase db=getReadableDatabase();Summary s=new Summary();
        s.places.addAll(places(db));long month=JournalMath.monthStart(now,zone);for(Place p:s.places)if(p.first>=month)s.monthPlaces++;
        s.walked=number(db,"SELECT TOTAL(metres) FROM trips WHERE walking=1");
        s.week=number(db,"SELECT TOTAL(metres) FROM trips WHERE walking=1 AND ended_at>=?",""+JournalMath.weekStart(now,zone));
        s.trips=(int)number(db,"SELECT COUNT(*) FROM trips WHERE arrived=1");return s;
    }
    /** Removes the place. The kilometres walked to it stay in the totals. */
    void remove(long id){getWritableDatabase().delete("places","id=?",new String[]{""+id});}
    void restore(Place p){
        ContentValues v=new ContentValues();v.put("id",p.id);v.put("name",p.name);v.put("lat",p.point.lat);v.put("lon",p.point.lon);v.put("first_at",p.first);v.put("last_at",p.last);v.put("visits",p.visits);
        getWritableDatabase().insertWithOnConflict("places",null,v,SQLiteDatabase.CONFLICT_REPLACE);
    }
    void clear(){SQLiteDatabase db=getWritableDatabase();db.beginTransaction();try{db.delete("trips",null,null);db.delete("places",null,null);db.setTransactionSuccessful();}finally{db.endTransaction();}}
}
