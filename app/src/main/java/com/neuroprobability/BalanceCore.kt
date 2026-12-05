package com.neuroprobability

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

// Historical counterfactual only. All money amounts are integer cents.
internal object BalanceCore {
    val lottoClasses = listOf("6+SZ","6","5+SZ","5","4+SZ","4","3+SZ","3","2+SZ")
    val euroClasses = listOf("5+2","5+1","5+0","4+2","4+1","3+2","4+0","2+2","3+1","3+0","1+2","2+1")
    val stakes = mapOf("lotto" to 120L, "euro" to 200L, "keno" to 100L)
    const val UNKNOWN_SZ = "SZ indisponibil"
    fun money(cents:Long):String = String.format(Locale.GERMANY,"%,d,%02d €",cents/100,kotlin.math.abs(cents%100)).let{if(cents in -99..-1)"-$it" else it}
    fun dateLabel(date:String)=LocalDate.parse(date).format(DateTimeFormatter.ofPattern("dd.MM.uuuu"))
    // SZ histogram is the subset of the full exact-hit histogram for matching SZ.
    fun lottoCounts(hist:List<Int>,sz:List<Int>?):Map<String,Int>{
        require(hist.size==7&&hist.all{it>=0});require(sz==null||sz.size==7&&sz.indices.all{sz[it] in 0..hist[it]})
        if(sz==null)return if(hist.drop(2).sum()==0) emptyMap() else mapOf(UNKNOWN_SZ to hist.drop(2).sum())
        val a=linkedMapOf<String,Int>()
        for(h in 6 downTo 3){a["$h+SZ"]=sz[h];a["$h"]=hist[h]-sz[h]};a["2+SZ"]=sz[2]
        return a.filterValues{it>0}
    }
    fun euroCounts(hist:List<Int>):Map<String,Int>{require(hist.size==18&&hist.all{it>=0});return euroClasses.associateWith{val p=it.split('+');hist[3*p[0].toInt()+p[1].toInt()]}.filterValues{it>0}}
    // Nominal fixed payouts at €1. KENO 9/9 and 10/10 require date-specific confirmation.
    val kenoEuros:Map<Int,Map<Int,Long>> = mapOf(
        2 to mapOf(2 to 6L),3 to mapOf(2 to 1L,3 to 16L),4 to mapOf(2 to 1L,3 to 2L,4 to 22L),
        5 to mapOf(3 to 2L,4 to 7L,5 to 100L),6 to mapOf(3 to 1L,4 to 2L,5 to 15L,6 to 500L),
        7 to mapOf(4 to 1L,5 to 12L,6 to 100L,7 to 1000L),8 to mapOf(0 to 1L,4 to 1L,5 to 2L,6 to 15L,7 to 100L,8 to 10000L),
        9 to mapOf(0 to 2L,5 to 2L,6 to 5L,7 to 20L,8 to 1000L,9 to 50000L),
        10 to mapOf(0 to 2L,5 to 2L,6 to 5L,7 to 15L,8 to 100L,9 to 1000L,10 to 100000L))
    fun kenoCounts(k:Int,hist:List<Int>):Map<String,Int>{require(k in 2..10&&hist.size==k+1&&hist.all{it>=0});return kenoEuros.getValue(k).keys.associate{"$it/$k" to hist[it]}.filterValues{it>0}}
    fun kenoQuotes(k:Int):Map<String,Long> = kenoEuros.getValue(k).filterKeys{!(k>=9&&it==k)}.mapKeys{"${it.key}/$k"}.mapValues{it.value*100}
    data class Model(val name:String,val count:Int,val categories:Map<String,Int>){init{require(count>=0&&categories.values.all{it>=0}&&categories.values.sum()<=count)}}
    data class Line(val cost:Long,val received:Long,val missing:Map<String,Int>){val complete get()=missing.isEmpty();val net get()=if(complete)received-cost else null}
    fun compute(model:Model,stake:Long,quotes:Map<String,Long>):Line{
        require(stake>=0&&quotes.values.all{it>=0});var received=0L;val missing=linkedMapOf<String,Int>()
        for((c,n)in model.categories)if(n>0){val q=quotes[c];if(q==null)missing[c]=n else received=Math.addExact(received,Math.multiplyExact(n.toLong(),q))}
        return Line(Math.multiplyExact(model.count.toLong(),stake),received,missing)
    }
    fun combine(lines:List<Line>):Line=Line(lines.sumOf{it.cost},lines.sumOf{it.received},lines.flatMap{it.missing.entries}.groupBy{it.key}.mapValues{(_,v)->v.sumOf{it.value}})
    // Source page must match game, date, and actual draw; only the main prize table is accepted.
    data class Quote(val amounts:Map<String,Long>,val source:String)
    fun parseCents(s:String):Long? {
        val t=s.trim();if(!Regex("(?:[0-9]{1,3}(?:\\.[0-9]{3})+|[0-9]+),[0-9]{2}\\s*(?:€|EUR)").matches(t))return null
        return t.substringBefore(',').replace(".","").toLong()*100+t.substringAfter(',').take(2).toLong()
    }
    private fun plain(html:String):String=html.replace(Regex("(?is)<(?:script|style)\\b[^>]*>.*?</(?:script|style)\\s*>")," ")
        .replace(Regex("(?s)<[^>]*>")," ").replace("&nbsp;"," ").replace("&#160;"," ").replace("&euro;","€").replace("&#8364;","€").replace("&#x20AC;","€",true).replace("\u00a0"," ").replace(Regex("\\s+")," ").trim()
    private fun numbersPattern(a:List<Int>)=a.joinToString("(?:[ ,]+|\\s+und\\s+)"){"0?$it"}
    fun parseArchive(html:String,game:String,date:String,main:List<Int>,extra:List<Int>,source:String):Quote {
        val classes=if(game=="lotto")lottoClasses else if(game=="euro")euroClasses else error("Joc invalid")
        val title=Regex("(?is)<h1\\b[^>]*>(.*?)</h1>").find(html)?.groupValues?.get(1)?.let(::plain)?:error("Titlul lipsește")
        require(title.contains(dateLabel(date))&&(if(game=="lotto")title.contains("Lottozahlen",true) else title.contains("Eurojackpot",true))){"Data sau jocul nu corespunde"}
        val firstTable=Regex("(?is)<table\\b").find(html)?.range?.first?:error("Tabel cote indisponibil")
        val text=plain(html.substring(0,firstTable))
        val prefix=if(game=="lotto")"Die Lottozahlen" else "Die Eurojackpot-Zahlen"
        val suffix=if(game=="lotto")"die Superzahl ist die" else "die Eurozahlen sind"
        val match=Regex("(?i)${Regex.escape(prefix)}.{0,80}?${Regex.escape(dateLabel(date))}\\s+lauten\\s+(${numbersPattern(main.sorted())})\\s*,?\\s*${Regex.escape(suffix)}\\s+(${numbersPattern(extra.sorted())})(?![0-9])").find(text)
        require(match!=null){"Numerele extrase nu pot fi confirmate"}
        val tables=Regex("(?is)<table\\b[^>]*>.*?</table>").findAll(html)
        val result=linkedMapOf<String,Long>()
        for(table in tables){val t=plain(table.value);if(!t.contains("Gewinnklasse",true)||!t.contains("Quote je Gewinn",true))continue
            val seen=mutableSetOf<Int>();result.clear()
            for(row in Regex("(?is)<tr\\b[^>]*>(.*?)</tr>").findAll(table.value)){
                val cells=Regex("(?is)<t[dh]\\b[^>]*>(.*?)</t[dh]>").findAll(row.groupValues[1]).map{plain(it.groupValues[1])}.toList()
                if(cells.size!=4)continue;val i=Regex("Klasse\\s+(\\d+)",RegexOption.IGNORE_CASE).matchEntire(cells[0])?.groupValues?.get(1)?.toInt()?:continue
                if(i !in 1..classes.size||!seen.add(i))error("Tabel cote invalid")
                val q=parseCents(cells[3]);if(q!=null&&cells[2].replace(".","").toLongOrNull()?.let{it>0}==true)result[classes[i-1]]=q
                else require(cells[3].equals("unbesetzt",true)||cells[2].trim()=="0"){"Cotă nepublicată sau format necunoscut"}
            }
            if(seen.size==classes.size)return Quote(result.toMap(),source)
        }
        error("Cotele complete nu sunt publicate")
    }
    // Source-checked baseline, bound to exact draw result. Unknown jackpot is not treated as zero.
    fun seed(game:String,date:String,main:List<Int>,extra:List<Int>):Quote?{
        val amounts=when(Triple(game,date,main.sorted() to extra.sorted())){
            Triple("lotto","2026-12-02",listOf(6,8,11,20,26,36) to listOf(5))->listOf(null,63174500L,634790L,286310L,13370L,3790L,1630L,890L,600L)
            Triple("euro","2026-12-01",listOf(18,23,25,37,39) to listOf(2,10))->listOf(null,32080750L,9046020L,442110L,27320L,13780L,9230L,2360L,1940L,1530L,1220L,1000L)
            Triple("euro","2026-12-04",listOf(16,22,23,42,49) to listOf(1,5))->listOf(null,60705300L,17117480L,736560L,39360L,17150L,13750L,2690L,2200L,1850L,1310L,1010L)
            else->return null
        }
        val classes=if(game=="lotto")lottoClasses else euroClasses
        return Quote(classes.zip(amounts).mapNotNull{(k,v)->v?.let{k to it}}.toMap(),"https://lottozahlen.de/${if(game=="lotto")"lotto" else "eurojackpot"}/$date/ (cotă publicată, verificată la 05.12.2026)")
    }
}
