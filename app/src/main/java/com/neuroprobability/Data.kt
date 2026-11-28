package com.neuroprobability
import java.time.LocalDate
import kotlin.math.*

data class Draw(val date:LocalDate,val numbers:Set<Int>,val extra:Set<Int> = emptySet())
class Archive(val game:Game){
    private val rows=sortedMapOf<LocalDate,Draw>()
    val draws get()=rows.values.toList()
    val url get()="https://raw.githubusercontent.com/dev-baris/lottery-archive/main/"+if(game==Game.EURO) "eu/eurojackpot/results.csv" else "de/lotto_6aus49/results.csv"
    fun merge(incoming:List<Draw>):Int{
        val next=rows.toMutableMap()
        for(d in incoming){require(d.date<=LocalDate.now() && d.numbers.size==game.drawn && d.numbers.all{it in 1..game.size}); require(d.extra.isEmpty() || (game==Game.EURO && d.extra.size==2 && d.extra.all{it in 1..12}) || (game==Game.LOTTO && d.extra.size==1 && d.extra.all{it in 0..9}));val old=next[d.date];require(old==null || (old.numbers==d.numbers && (old.extra.isEmpty() || d.extra.isEmpty() || old.extra==d.extra))){"Conflict la ${d.date}"};next[d.date]=if(d.extra.isEmpty() && old!=null)old else d}
        val added=next.size-rows.size;rows.putAll(next);return added
    }
    fun parse(csv:String,remote:Boolean=false):List<Draw>{
        val lines=csv.trim().removePrefix("\uFEFF").lines().filter{it.isNotBlank()};require(lines.isNotEmpty());val header=(listOf("date")+(1..game.drawn).map{"n$it"}).joinToString(",")
        val full=header+if(game==Game.EURO) ",e1,e2" else ",superzahl"
        val hasExtra=lines.first().trim()==full
        require(hasExtra || (!remote && lines.first().trim()==header)){"Antet CSV incompatibil"}
        return lines.drop(1).map{line->val p=line.trim().split(',');require(p.size==1+game.drawn+if(hasExtra)(if(game==Game.EURO)2 else 1)else 0);Draw(LocalDate.parse(p[0]),p.drop(1).take(game.drawn).map{it.toInt()}.toSet(),p.drop(1+game.drawn).filter{it.isNotBlank()}.map{it.toInt()}.toSet())}.also{if(remote)require(it.isNotEmpty())}
    }
    fun csv()=(listOf("date,"+(1..game.drawn).joinToString(","){"n$it"}+if(game==Game.EURO)",e1,e2" else ",superzahl")+draws.map{it.date.toString()+","+it.numbers.sorted().joinToString(",")+","+if(it.extra.isEmpty()) (if(game==Game.EURO)"," else "") else it.extra.sorted().joinToString(",")}).joinToString("\n")
}
class Profile(val game:Game,val history:List<Draw>){
    fun count(n:Int,k:Int)=history.takeLast(k).count{n in it.numbers}
    fun gap(n:Int)=history.asReversed().indexOfFirst{n in it.numbers}.let{if(it<0)history.size else it}
    fun streak(n:Int)=history.asReversed().takeWhile{n in it.numbers}.size
    fun features(n:Int):DoubleArray {val base=game.drawn.toDouble()/game.size;fun freq(k:Int):Double {val m=minOf(k,history.size);return if(m==0)0.0 else ((count(n,k)/m.toDouble()-base)/base).coerceIn(-1.0,2.0)};return doubleArrayOf(freq(10),freq(25),freq(50),freq(100),freq(500),freq(history.size), (gap(n)*base-1).coerceIn(-1.0,2.0),streak(n).toDouble().coerceAtMost(3.0)-base)}
    fun matrix()=Array(game.size){features(it+1)}
}
