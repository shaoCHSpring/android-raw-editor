import com.raweditor.app.model.*;
import com.raweditor.app.processing.*;
import com.raweditor.app.data.EditCodec;
import java.util.*;

class ToolsCheck {
    public static void main(String[] args){
        var p=new EditParameters();
        var history=new EditHistory();
        var auto=AutoAdjust.INSTANCE;
        int[] gray=new int[400*200]; Arrays.fill(gray,0x353535);
        var brighter=auto.tune(p,gray,false);
        assert brighter.getExposure()>0;
        Arrays.fill(gray,0xd0d0d0);
        var darker=auto.tune(p,gray,true);
        assert darker.getExposure()<0 && auto.level(gray,400,200)==null;
        history.record(p,brighter);history.record(brighter,darker);
        assert history.jump(darker,0).equals(p);
        assert history.snapshots(p).equals(List.of(p,brighter,darker));
        assert history.jump(p,2).equals(darker);
        assert history.undo(darker).equals(brighter);
        for(int y=0;y<200;y++) for(int x=0;x<400;x++){
            int l=(int)Math.max(0,Math.min(255,(y-60-x*.1)*45+120));
            gray[y*400+x]=l*65793;
        }
        Float correction=auto.level(gray,400,200);
        assert correction!=null && Math.abs(correction+5.71)<1.5 : correction;
        for(int turn=0;turn<4;turn++) for(int flip=0;flip<4;flip++) for(float angle:new float[]{-45,0,27,45}){
            var crop=new CropState(turn,(flip&1)!=0,(flip&2)!=0,null,CropAspect.Free,angle,.85f,-.9f);
            var geo=new Geometry(crop,6000,4000);
            for(int i=0;i<=10;i++) for(int j=0;j<=10;j++){
                var q=geo.source(i/10f,j/10f);
                assert q.getX()>=-1e-5 && q.getX()<=1.00001f && q.getY()>=-1e-5 && q.getY()<=1.00001f;
            }
            var m=new LocalMask(MaskKind.Linear,.5f,.5f,.8f,.8f,.5f,.2f,.5f,0,false,1,0,0,List.of(),Combine.Intersect);
            var edit=p.copy(0,0,0,0,0,0,0,0,0,0,2,p.getCurvePoints(),crop,0,0,p.getHsl(),List.of(m,m),p.getFinish());
            assert EditCodec.INSTANCE.decode(EditCodec.INSTANCE.encode(edit)).equals(edit);
        }
        assert Combine.Add.merge(.2f,.9f)==.9f;
        assert Combine.Subtract.merge(.8f,1f)==0f;
        assert Combine.Intersect.merge(.3f,.5f)==.15f;
        System.out.println("Auto adjustments, leveling, geometry, history, combined masks and persistence passed.");
    }
}
