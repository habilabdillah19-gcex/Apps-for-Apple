package com.habilabdillah.geoar;
public final class DestinationPickerChecks {
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args){
        DestinationPicker p=new DestinationPicker();
        check(!p.select(1,1)&&!p.canConfirm()&&p.finish()==null);
        p.begin(null);check(!p.canConfirm());
        check(!p.select(Double.NaN,2)&&!p.select(91,2)&&!p.select(1,Double.POSITIVE_INFINITY));
        check(p.select(-6.6,106.8)&&p.canConfirm());
        check(p.select(-6.7,106.9)&&Math.abs(p.point().lon-106.9)<1e-9);
        check(DestinationPicker.label(p.point()).equals("Titik -6.70000, 106.90000"));
        RouteGeometry.Point first=p.finish();check(first.lat==-6.7&&!p.canConfirm()&&p.point()==null);
        p.begin(first);check(p.canConfirm()&&p.point()==first);
        check(p.select(0,190)&&p.point().lon==-170);
        p.cancel();check(!p.canConfirm()&&p.point()==null&&first.lat==-6.7);
        check(!p.select(0,0));
        System.out.println("Manual destination checks passed");
    }
}
