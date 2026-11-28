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
// Single pass across history for all supported frequency windows.
class NumberProfile(val size:Int,val drawn:Int,val rows:List<Set<Int>>){
    private val windows=(listOf(10,25,50,100,500,rows.size).distinct())
    private val counts=windows.associateWith{IntArray(size+1)}
    private val gaps=IntArray(size+1){rows.size}
    private val streaks=IntArray(size+1)
    init{val active=BooleanArray(size+1){true};for(i in rows.indices.reversed()){val distance=rows.lastIndex-i;val row=rows[i];for(n in row){if(gaps[n]==rows.size)gaps[n]=distance;for(w in windows)if(distance<w)counts.getValue(w)[n]++};if(distance==0)for(n in 1..size)active[n]=n in row;for(n in 1..size)if(active[n]){if(n in row)streaks[n]++ else active[n]=false}}}
    fun count(n:Int,k:Int)=counts[k]?.get(n)?:rows.takeLast(k).count{n in it}
    fun gap(n:Int)=gaps[n]
    fun streak(n:Int)=streaks[n]
    fun features(n:Int):DoubleArray {val base=drawn.toDouble()/size;fun freq(k:Int):Double {val m=minOf(k,rows.size);return if(m==0)0.0 else ((count(n,k)/m.toDouble()-base)/base).coerceIn(-1.0,2.0)};return doubleArrayOf(freq(10),freq(25),freq(50),freq(100),freq(500),freq(rows.size),(gap(n)*base-1).coerceIn(-1.0,2.0),streak(n).toDouble().coerceAtMost(3.0)-base)}
    fun matrix()=Array(size){features(it+1)}
}
class Profile(val game:Game,val history:List<Draw>){
    private val data=NumberProfile(game.size,game.drawn,history.map{it.numbers})
    fun count(n:Int,k:Int)=data.count(n,k)
    fun gap(n:Int)=data.gap(n)
    fun streak(n:Int)=data.streak(n)
    fun features(n:Int)=data.features(n)
    fun matrix()=data.matrix()
}

// Descriptive frequency categories; z-score against the theoretical marginal rate.
fun temperature(hits:Int, rounds:Int, probability:Double):String {
    if(rounds<=0 || probability<=0.0 || probability>=1.0)return "—"
    val z=(hits-rounds*probability)/sqrt(rounds*probability*(1-probability))
    return when {z>=2 -> "FIERBINTE";z>=1 -> "CALD";z<=-2 -> "FOARTE RECE";z<=-1 -> "RECE";else -> "NEUTRU"}
}
