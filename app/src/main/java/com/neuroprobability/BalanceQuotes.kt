package com.neuroprobability

import android.content.Context
import java.net.HttpURLConnection
import java.net.URL

// Disposable cache: reports remain in their original stores; no change to engines or databases.
internal class BalanceQuotes(context:Context){
    private val prefs=context.applicationContext.getSharedPreferences("np-balance-quotes-v1",Context.MODE_PRIVATE)
    fun get(game:String,date:String,main:List<Int>,extra:List<Int>,online:Boolean):BalanceCore.Quote?{
        if(game=="keno")return null
        BalanceCore.seed(game,date,main,extra)?.let{return it}
        if(extra.isEmpty()||main.isEmpty())return null
        val url="https://lottozahlen.de/${if(game=="lotto")"lotto" else "eurojackpot"}/$date/"
        val key="$game|$date|${main.sorted()}|${extra.sorted()}"
        val classes=if(game=="lotto")BalanceCore.lottoClasses else BalanceCore.euroClasses
        val cached=prefs.getString(key,"").orEmpty()
        if(cached.startsWith("v1;"))runCatching{
            val pairs=cached.removePrefix("v1;").split(';').filter{it.isNotBlank()}.map{val x=it.split('=');require(x.size==2&&x[0] in classes);x[0] to x[1].toLong().also{v->require(v>=0)}}
            require(pairs.map{it.first}.distinct().size==pairs.size);BalanceCore.Quote(pairs.toMap(),url+" (cache local)")
        }.getOrNull()?.let{return it}
        if(!online)return null
        return runCatching{
            val c=URL(url).openConnection() as HttpURLConnection;c.connectTimeout=10000;c.readTimeout=12000;c.instanceFollowRedirects=false;c.setRequestProperty("User-Agent","NeuroProbability/7.2 (historical research)")
            val html=try{require(c.responseCode==200){"HTTP ${c.responseCode}"};c.inputStream.bufferedReader(Charsets.UTF_8).use{r->val b=StringBuilder();val buf=CharArray(8192);while(true){val n=r.read(buf);if(n<0)break;b.append(buf,0,n);require(b.length<=2_000_000){"Răspuns prea mare"}};b.toString()}}finally{c.disconnect()}
            val q=BalanceCore.parseArchive(html,game,date,main,extra,url)
            // The cache key binds validated amounts to the exact game, date and result.
            val payload="v1;"+q.amounts.entries.joinToString(";"){"${it.key}=${it.value}"}
            prefs.edit().putString(key,payload).apply();q
        }.getOrNull()
    }
}
