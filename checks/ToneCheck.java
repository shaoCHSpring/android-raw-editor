import com.raweditor.app.model.EditParameters;
import com.raweditor.app.processing.ColorTemperature;
import com.raweditor.app.processing.ToneProcessor;
import java.util.Arrays;

// Run with java -ea -cp <compiled Kotlin classes + stdlib + coroutines> checks/ToneCheck.java
class ToneCheck {
    public static void main(String[] args) {
        var defaults = new EditParameters();
        for (float s : new float[]{-1, -.5f, -.09f, .09f, .5f, 1}) {
            var p = defaults.copy(0,0,0,s,0,0,0,0,0,0,2,defaults.getCurvePoints(),defaults.getCrop());
            var tone = (ToneProcessor.RowTone) ToneProcessor.INSTANCE.prepare(p, null);
            int[] ramp = new int[65536*3];
            for (int i=0; i<ramp.length; i++) ramp[i] = i/3;
            tone.apply(ramp,0,65536);
            assert ramp[0] == 0;
            for (int i=0; i<65536; i++) {
                int y = ramp[3*i];
                assert y == ramp[3*i+1] && y == ramp[3*i+2];
                assert i == 0 || y >= ramp[3*i-3];
                assert i < 32768 || y == i;
                assert s > 0 ? y >= i : y <= i;
            }
            int[] color = {999, 8000,4000,2000, 999};
            tone.apply(color,1,1);
            assert color[0] == 999 && color[4] == 999;
            assert Math.abs(color[1]-2*color[2]) <= 1;
            System.out.println("shadows=" + s + " 8192 -> " + ramp[3*8192]);
        }
        var wb = ColorTemperature.INSTANCE;
        float[] base = {2100,1024,1540,1019};
        assert Arrays.equals(base,wb.cameraGains(base,0,0));
        for (int t=-100;t<=100;t++) {
            for (int u=-100;u<=100;u++) {
                float[] g = wb.cameraGains(base,t/100f,u/100f);
                assert Math.abs(g[1]/g[3]-base[1]/base[3]) < 1e-6;
                for (float x : g) assert x>0 && Float.isFinite(x);
            }
        }
        float[] tint = wb.cameraGains(base,0,.09f);
        for (int i=0;i<4;i++) assert Math.abs(tint[i]/base[i]-1)<.01;
        System.out.println("tint +0.09: " + Arrays.toString(tint));
    }
}
