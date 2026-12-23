package com.habilabdillah.geoar;

import android.content.Context;
import android.hardware.*;

/** Accelerometer readings to steps. Listens only while the walker navigates with the app open; nothing is stored. */
final class StepSensor implements SensorEventListener {
    interface Listener {void onSteps(int count,double stride,long nanos);}
    private final SensorManager manager;private final Sensor sensor;private final Listener listener;
    private PositionEngine.Steps steps=new PositionEngine.Steps();private boolean on;
    StepSensor(Context c,Listener l){manager=(SensorManager)c.getSystemService(Context.SENSOR_SERVICE);sensor=manager==null?null:manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);listener=l;}
    void set(boolean wanted){
        if(sensor==null||wanted==on)return;on=wanted;
        if(on){steps=new PositionEngine.Steps();on=manager.registerListener(this,sensor,SensorManager.SENSOR_DELAY_GAME);}else manager.unregisterListener(this);
    }
    @Override public void onSensorChanged(SensorEvent e){
        if(!on)return;int n=steps.add(e.timestamp,e.values[0],e.values[1],e.values[2]);if(n>0)listener.onSteps(n,steps.stride(),e.timestamp);
    }
    @Override public void onAccuracyChanged(Sensor s,int accuracy){}
}
