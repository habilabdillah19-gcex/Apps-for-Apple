package com.habilabdillah.geoar;

public class UiStateChecks {
    static void check(boolean pass)throws Exception{if(!pass)throw new Exception("Unexpected navigation UI state");}
    public static void main(String[] args)throws Exception{
        check(UiState.stage(false,false,false,false,false)==UiState.Stage.HOME);
        check(UiState.stage(false,true,false,true,true)==UiState.Stage.SEARCHING);
        check(UiState.stage(false,false,true,true,false)==UiState.Stage.ROUTING);
        check(UiState.stage(false,false,false,true,false)==UiState.Stage.DESTINATION);
        check(UiState.stage(false,false,false,true,true)==UiState.Stage.PREVIEW);
        check(UiState.stage(true,false,false,true,true)==UiState.Stage.NAVIGATING);
        check(UiState.stage(true,false,false,false,true)==UiState.Stage.HOME);
        for(UiState.Stage s:UiState.Stage.values()){
            check(!UiState.canCalculate(s,false)&&!UiState.canStart(s,false));
            check(UiState.canCalculate(s,true)==(s==UiState.Stage.DESTINATION));
            check(UiState.canStart(s,true)==(s==UiState.Stage.PREVIEW));
        }
    }
}
