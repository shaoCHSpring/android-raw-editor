import com.raweditor.app.model.EditParameters;
import com.raweditor.app.processing.*;
import java.util.Arrays;
import kotlin.Unit;

class LocalCheck {
    public static void main(String[] args) {
        var wb = ColorTemperature.INSTANCE;
        assert wb.neutralize(0,0,0) == null && wb.neutralize(255,254,253) == null;
        assert wb.neutralize(120,120,120).getFirst() == 0;
        assert wb.neutralize(165,150,135).getFirst() < 0;
        assert wb.neutralize(135,150,165).getFirst() > 0;
        assert wb.neutralize(145,160,145).getSecond() > 0;
        var p = new EditParameters();
        for (int w : new int[]{1,57,521}) {
            int h = 71;
            int[] src = new int[w*h*3];
            for(int i=0;i<src.length;i++) src[i] = 28000 + (i/3 % 2)*4000;
            for(float c : new float[]{-1,0,1}) for(float d : new float[]{-1,0,1}) {
                var edit = p.copy(0,0,0,0,0,0,0,0,0,0,2,p.getCurvePoints(),p.getCrop(),c,d,p.getHsl(),p.getMasks(),p.getFinish());
                var local = LocalTone.Companion.build(w,h,edit,(line,y)->{
                    System.arraycopy(src,y*w*3,line,0,line.length);
                    return Unit.INSTANCE;
                });
                if(c==0 && d==0){assert local==null;continue;}
                int[] full=src.clone(), parts=src.clone();
                local.apply(full,0,0,h);
                for(int y=0;y<h;y+=7){
                    int end=Math.min(h,y+7);
                    int[] band=Arrays.copyOfRange(src,y*w*3,end*w*3);
                    local.apply(band,0,y,end-y);
                    System.arraycopy(band,0,parts,y*w*3,band.length);
                }
                assert Arrays.equals(full,parts);
                for(int i=0;i<full.length;i+=3){
                    assert full[i]>=0 && full[i]<=65535;
                    assert full[i]==full[i+1] && full[i]==full[i+2];
                }
                if(d==0) assert c*(full[3]-full[0]-4000)>0;
                if(c==0) assert d*(src[0]-full[0])>0;
            }
        }
        System.out.println("White balance, detail, haze and band continuity passed.");
    }
}
