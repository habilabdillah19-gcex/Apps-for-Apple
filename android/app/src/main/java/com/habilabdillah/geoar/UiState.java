package com.habilabdillah.geoar;

/** Keeps mutually exclusive map actions in step with route and request state. */
final class UiState {
    enum Stage { HOME, SEARCHING, ROUTING, DESTINATION, PREVIEW, NAVIGATING }
    private UiState(){}
    static Stage stage(boolean navigating,boolean searching,boolean routing,boolean destination,boolean route){
        if(searching)return Stage.SEARCHING;
        if(routing)return Stage.ROUTING;
        if(!destination)return Stage.HOME;
        if(!route)return Stage.DESTINATION;
        return navigating?Stage.NAVIGATING:Stage.PREVIEW;
    }
    static boolean canCalculate(Stage stage,boolean gps){return gps&&stage==Stage.DESTINATION;}
    static boolean canStart(Stage stage,boolean gps){return gps&&stage==Stage.PREVIEW;}
}
