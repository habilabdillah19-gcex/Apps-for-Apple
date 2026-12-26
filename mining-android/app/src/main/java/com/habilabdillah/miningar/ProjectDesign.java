package com.habilabdillah.miningar;
import java.util.*;
final class ProjectDesign {
    static Design merge(Map<String,Design> files){
        List<Design.StringLine> lines=new ArrayList<>();int skipped=0,count=0;
        for(Map.Entry<String,Design> entry:files.entrySet()){
            Design d=entry.getValue();count+=d.vertices;skipped+=d.skipped;
            if(count>DxfReader.MAX_VERTICES)throw new IllegalArgumentException("Batas proyek 100.000 vertex");
            for(Design.StringLine l:d.lines)lines.add(new Design.StringLine(entry.getKey()+" / "+l.layer,l.points,l.closed));
        }
        return new Design(lines,skipped,6);
    }
}
