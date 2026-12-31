package com.raweditor.app.data

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.InputStream

data class Review(val stars:Int=0,val heart:Boolean=false,val flag:Int=0,val picked:Boolean=false) {
    fun write(ctx:Context,uri:Uri) {
        ctx.getSharedPreferences("review",0).edit().putInt(uri.toString(),stars+(if(heart) 8 else 0)+
            (flag+1)*16+(if(picked)64 else 0)).apply()
    }
    companion object {
        fun read(ctx:Context,uri:Uri):Review {
            val n=ctx.getSharedPreferences("review",0).getInt(uri.toString(),16)
            return Review(n and 7,n and 8!=0,(n shr 4 and 3)-1,n and 64!=0)
        }
    }
}

fun digest(stream:InputStream):String=stream.use {
    val sha=java.security.MessageDigest.getInstance("SHA-256")
    val buf=ByteArray(131072)
    while(true){
        val n=it.read(buf)
        if(n<0) break
        sha.update(buf,0,n)
    }
    android.util.Base64.encodeToString(sha.digest(),android.util.Base64.NO_WRAP)
}
fun LibraryPhoto.digest(ctx:Context):String? {
    val prefs=ctx.getSharedPreferences("raw_digest",0)
    return prefs.getString(id,null) ?: runCatching { digest(File(storedPath).inputStream()) }.getOrNull()?.also {
        prefs.edit().putString(id,it).apply()
    }
}
