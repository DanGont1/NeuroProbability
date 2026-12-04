package com.neuroprobability

import java.time.LocalDate

// Experimental, independent of the six-number ranking and selection engine.
// A score is descriptive, not a probability. All input is restricted to the active 50 draws.
internal data class SzDigit(val digit:Int,val zone:Int,val frequencies:List<Int>,val f50:Int,val rank:Double,val delta5:Double,val score:Double)
internal data class SzChoice(val digit:Int,val shape:String,val shapeN:Int,val dayN:Int,val shapeBonus:Double,val dayBonus:Double)
internal data class SzPlan(val digits:List<SzDigit>,val choices:List<SzChoice>,val control:List<Int>,val cap:Int,val requestedCap:Int,val dayN:Int,val shapeSamples:Int)
internal object SzEngine {
    const val VERSION="NP-SZ-01"
    const val DEFAULT_CAP=3
    private fun ranks(v:List<Double>):List<Double>{
        val order=v.indices.sortedWith(compareByDescending<Int>{v[it]}.thenBy{it});val a=DoubleArray(v.size);var i=0
        while(i<v.size){var j=i+1;while(j<v.size&&v[order[i]]==v[order[j]])j++;for(k in i until j)a[order[k]]=(i+1+j)/2.0;i=j};return a.toList()
    }
    private fun checked(input:List<Draw>):List<Draw>{require(input.size==50&&input.map{it.date}.distinct().size==50){"SZ: necesare exact 50 de extrageri"};return input.sortedBy{it.date}}
    private fun windows(ws:List<Int>){require(ws.isNotEmpty()&&ws.size<=3&&ws.distinct().size==ws.size&&ws.all{it in 5..50})}
    private fun freq(rows:List<Draw>,end:Int,w:Int):List<Int>{val f=IntArray(10);for(i in maxOf(0,end-w) until end)rows[i].sz?.let{f[it]++};return f.toList()}
    private fun combined(rows:List<Draw>,end:Int,ws:List<Int>):List<Double>{val rs=ws.map{w->ranks(freq(rows,end,w).map{it.toDouble()})};return (0..9).map{d->rs.map{it[d]}.average()}}
    fun analyze(input:List<Draw>,ws:List<Int>):List<SzDigit>{
        val rows=checked(input);windows(ws);val known=rows.count{it.sz!=null};require(known==50){"SZ indisponibil: $known/50 cifre cunoscute"}
        val now=combined(rows,50,ws);val prev=combined(rows,45,ws);val rank=ranks(now.map{-it});val zones=IntArray(10)
        // Neutral deterministic tie ordering by digit, for color labels only.
        (0..9).sortedWith(compareBy<Int>{rank[it]}.thenBy{it}).forEachIndexed{i,d->zones[d]=if(i<3)0 else if(i<7)1 else 2}
        val fs=ws.map{freq(rows,50,it)};val all=freq(rows,50,50)
        // Five-step comparison follows the existing rolling-window convention: a 50-window
        // at the earlier snapshot is truncated at the beginning of the same active dataset.
        return (0..9).map{d->val delta=prev[d]-now[d];SzDigit(d,zones[d],fs.map{it[d]},all[d],rank[d],delta,(10-now[d])/9.0+0.15*delta/9.0)}
    }
    private fun zonesAt(rows:List<Draw>,end:Int,ws:List<Int>):Map<Int,Int>{
        require(end>=ws.maxOrNull()!!)
        val rs=ws.map{w->val f=IntArray(49);for(i in end-w until end)for(n in rows[i].balls)f[n-1]++;ranks(f.map{it.toDouble()})}
        val rank=ranks((0..48).map{j->-rs.sumOf{it[j]}});return rank.indices.sortedWith(compareBy<Int>{rank[it]}.thenBy{it}).mapIndexed{i,j->(j+1) to (if(i<16)0 else if(i<33)1 else 2)}.toMap()
    }
    private fun shape(t:List<Int>,zones:Map<Int,Int>):String=(0..2).joinToString("-"){z->t.count{zones.getValue(it)==z}.toString()}
    // Conservative descriptive gate. Not a significance test or evidence of predictive power.
    // A group must contain >= 8 draws, the digit >= 3 occurrences, and show a >= 15 point
    // excess above its reference rate. The resulting bonus is bounded and shrunk.
    private fun bonus(group:List<Int>,reference:List<Int>,digit:Int):Double{
        if(group.size<8||reference.isEmpty())return 0.0
        val n=group.count{it==digit};if(n<3)return 0.0
        val excess=n.toDouble()/group.size-reference.count{it==digit}.toDouble()/reference.size
        return if(excess>=0.15)minOf(0.10,excess*group.size/(group.size+10.0)) else 0.0
    }
    fun plan(input:List<Draw>,c:Config,tickets:List<List<Int>>,mainZones:Map<Int,Int>,target:LocalDate,seed:Long,requestedCap:Int=DEFAULT_CAP,progress:(GenerationStep)->Unit={}):SzPlan{
        val rows=checked(input);require(target==DrawArchive.next(rows.last().date));require(tickets.size==c.count&&tickets.all{it.size==6&&it.distinct().size==6&&it.all{n->n in 1..49}});require(mainZones.size==49&&mainZones.values.all{it in 0..2});require(requestedCap in 1..100)
        val stage="Superzahl · analiză separată";progress(GenerationStep(stage,0,10));val info=analyze(rows,c.windows);progress(GenerationStep(stage,10,10))
        val size=tickets.size;val cap=maxOf((size+9)/10, minOf(requestedCap, if(size>1)size-1 else 1))
        val reference=rows.takeLast(c.windows.maxOrNull()!!);val ref=reference.mapNotNull{it.sz};val day=reference.filter{it.date.dayOfWeek==target.dayOfWeek}.mapNotNull{it.sz}
        // Only classify a historical outcome if its complete prior windows fit inside these 50 rows.
        val groups=mutableMapOf<String,MutableList<Int>>();val shapeRef=mutableListOf<Int>()
        for(i in c.windows.maxOrNull()!! until rows.size){val d=rows[i];val sz=d.sz?:continue;val sh=shape(d.balls,zonesAt(rows,i,c.windows));groups.getOrPut(sh){mutableListOf()}.add(sz);shapeRef.add(sz)}
        val rand=java.util.Random(seed xor 0x535A6636L);val tie=(0..9).toMutableList().also{java.util.Collections.shuffle(it,rand)};val order=tie.withIndex().associate{it.value to it.index}
        val used=IntArray(10);val choices=mutableListOf<SzChoice>();val assign="Superzahl · distribuție pe combinații";progress(GenerationStep(assign,0,size))
        for(t in tickets){val sh=shape(t,mainZones);val group=groups[sh]?:emptyList();val db=(0..9).map{bonus(day,ref,it)};val sb=(0..9).map{bonus(group,shapeRef,it)}
            val digit=(0..9).filter{used[it]<cap}.maxWithOrNull(compareBy<Int>{info[it].score+db[it]+sb[it]-0.15*used[it]}.thenBy{-order.getValue(it)})!!
            used[digit]++;choices.add(SzChoice(digit,sh,group.size,day.size,sb[digit],db[digit]));progress(GenerationStep(assign,choices.size,size))
        }
        // Matched-cap random control on the exact same six-number combinations.
        val controlRand=java.util.Random(seed xor 0x434F4E54L);val cu=IntArray(10)
        val control=List(size){val avail=(0..9).filter{cu[it]<cap};val d=avail[controlRand.nextInt(avail.size)];cu[d]++;d}
        return SzPlan(info,choices,control,cap,requestedCap,day.size,shapeRef.size)
    }
    fun histogram(tickets:List<List<Int>>,digits:List<Int>,draw:Draw):List<Int>{require(tickets.size==digits.size&&digits.all{it in 0..9});val actual=requireNotNull(draw.sz);val h=IntArray(7);for(i in tickets.indices)if(digits[i]==actual)h[tickets[i].count{it in draw.balls}]++;return h.toList()}
}
