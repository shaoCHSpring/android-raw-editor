package com.raweditor.app.ui.editor

import android.graphics.RuntimeShader
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.platform.LocalView
import com.raweditor.app.model.EditParameters
import com.raweditor.app.model.Finish

// The original camera-WB bitmap is the shader input. Never apply this to an already toned image.
internal fun EditParameters.fastPreviewCompatible() =
    isWbNeutral && highlightRecovery==2 &&
    clarity==0f && dehaze==0f && masks.isEmpty() && finish==Finish() && crop.distortion==0f

private val controls=setOf("曝光","对比度","高光","阴影","白色","黑色","自然饱和度","饱和度")

@Composable
internal fun gpuEffect(enabled:Boolean,active:String?,p:EditParameters):RenderEffect? {
    if(!enabled || android.os.Build.VERSION.SDK_INT<33 || !LocalView.current.isHardwareAccelerated) return null
    val engine=remember { runCatching { FastTone() }.getOrNull() } ?: return null
    if((active !in controls && active!="曲线" && active!="明度" && active?.endsWith("色相")!=true) || !p.fastPreviewCompatible()) return null
    return remember(engine,p) { runCatching { engine.effect(p) }.getOrNull() }
}

@androidx.annotation.RequiresApi(33)
private class FastTone {
    private val shader=RuntimeShader("""
        uniform shader photo;
        uniform shader curve;
        uniform shader mixer;
        float3 mixHsl(float3 c){
            float hi=max(c.r,max(c.g,c.b)),lo=min(c.r,min(c.g,c.b)),d=hi-lo;
            if(d<0.00001)return c;
            float h=hi==c.r?(c.g-c.b)/d:(hi==c.g?2.0+(c.b-c.r)/d:4.0+(c.r-c.g)/d);
            if(h<0.0)h+=6.0;
            float3 a=(mixer.eval(float2(0.5+h*240.0,0.5)).rgb*255.0-128.0)/127.0;
            float l=(hi+lo)*0.5;
            float s=clamp(d/max(0.00001,1.0-abs(2.0*l-1.0)),0.0,1.0);
            float mask=min(1.0,d*12.6);
            l+=a.b*mask*l*(1.0-l)*0.95;
            s=clamp(s+(a.g<0.0?s*a.g:a.g*s*(1.0-s)*1.6),0.0,1.0);
            h+=a.r*0.5*mask;
            float3 wave=abs(fract((h+float3(0.0,4.0,2.0))/6.0)*6.0-3.0);
            return l+(clamp(wave-1.0,0.0,1.0)-0.5)*s*(1.0-abs(2.0*l-1.0));
        }
        uniform float4 light;
        uniform float4 colorParams;
        float channel(float v) {
            v *= exp2(light.x);
            if(v>0.5) {
                float hi=0.5+pow(v-0.5,exp2(-0.9*light.y));
                v=mix(v,hi,smoothstep(0.5,0.55,v));
            }
            float t=pow(clamp(v,0.0,1.0),exp2(0.6*(colorParams.y-colorParams.x)));
            return curve.eval(float2(t*1023.0+0.5,0.5)).r;
        }
        float peak(float3 c){return max(c.r,max(c.g,c.b));}
        float low(float3 c){return min(c.r,min(c.g,c.b));}
        half4 main(float2 xy) {
            half4 pixel=photo.eval(xy);
            float3 c=float3(channel(pixel.r),channel(pixel.g),channel(pixel.b));
            float3 weights=float3(54.0,183.0,19.0)/256.0;
            float w=max(0.0,1.0-2.0*dot(weights,c));
            c*=min(exp2(light.z*1.35*w*w),1.0/max(0.00001,peak(c)));
            float y=dot(weights,c);
            float k=4.0*y*(1.0-y);
            float delta=0.70*light.w*(0.65+0.35*abs(light.w))*(y-0.5)*k*k;
            c+=clamp(delta,-0.5*low(c),0.5*(1.0-peak(c)));
            c=mixHsl(c);
            float sat=(peak(c)-low(c))/max(0.00001,peak(c));
            float factor=(1.0+colorParams.z*(1.0-sat))*(1.0+colorParams.w);
            c+=(c-(c.r+c.g+c.b)/3.0)*(factor-1.0);
            return half4(clamp(c,0.0,1.0),pixel.a);
        }
    """.trimIndent())

    private var previous:EditParameters?=null
    fun effect(p:EditParameters):RenderEffect {
        fun table(key:String,data:IntArray){
            val bmp=android.graphics.Bitmap.createBitmap(data,data.size,1,android.graphics.Bitmap.Config.ARGB_8888)
            val clamp=android.graphics.Shader.TileMode.CLAMP
            shader.setInputBuffer(key,android.graphics.BitmapShader(bmp,clamp,clamp).apply {setFilterMode(android.graphics.BitmapShader.FILTER_MODE_LINEAR)})
        }
        if(previous?.curvePoints!=p.curvePoints){
            val map=com.raweditor.app.processing.ToneProcessor.buildCurveLut(p.curvePoints)
            table("curve",IntArray(1024){android.graphics.Color.rgb((map[it*65535/1023]*255+0.5f).toInt(),0,0)})
        }
        if(previous?.hsl!=p.hsl)table("mixer",com.raweditor.app.processing.ColorMixer(p.hsl).samples())
        previous=p
        shader.setFloatUniform("light",p.exposure,p.highlights,p.shadows,p.contrast)
        shader.setFloatUniform("colorParams",p.whites,p.blacks,p.vibrance,p.saturation)
        return android.graphics.RenderEffect.createRuntimeShaderEffect(shader,"photo").asComposeRenderEffect()
    }
}
