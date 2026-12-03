package com.neuroprobability
import java.io.File
import java.time.LocalDate
import kotlin.math.abs
fun main(){
    val source=File("app/src/main/assets/modern_ordered.csv")
    check(source.readLines().filter{it.isNotBlank()}.size==51)
    val rows=source.useLines{DrawArchive.parse(it)};check(rows.size==50)
    check(rows.zipWithNext().all{(a,b)->a.date<b.date});check(DrawArchive.parse(DrawArchive.csv(rows).lineSequence())==rows)
    val new=Draw(DrawArchive.next(rows.last().date),listOf(1,2,3,4,5,6),4)
    val updated=DrawArchive.merge(rows,listOf(new));check(updated.size==50&&updated.first()==rows[1]&&updated.last()==new)
    check(DrawArchive.merge(updated,listOf(new))==updated)
    check(runCatching{DrawArchive.merge(updated,listOf(new.copy(balls=listOf(1,2,3,4,5,7))))}.isFailure)
    check(runCatching{RankEngine.analyze(rows+new,Config.presets.last())}.isFailure)
    check(runCatching{RankEngine.analyze(rows.drop(1),Config.presets.last())}.isFailure)
    for(c in Config.presets){val a=RankEngine.analyze(rows,c);check(a.size==49);check(abs(a.sumOf{it.rank}-1225.0)<1e-8);check(a.groupingBy{it.zone}.eachCount()==mapOf(0 to 16,1 to 17,2 to 16));check(a.sumOf{it.frequency50}==300);for(k in c.windows.indices)check(a.sumOf{it.frequency[k]}==c.windows[k]*6)
        val ts=RankEngine.select(a,c,20261203);check(ts.size==10);check(ts.map{it.balls}.distinct().size==10);check(ts==RankEngine.select(a,c,20261203));for(i in ts.indices)for(j in 0 until i)check(ts[i].balls.intersect(ts[j].balls.toSet()).size<=3)
        check(ts.zipWithNext().all{(x,y)->x.score>=y.score});check(RankEngine.histogram(ts.map{it.balls},new).sum()==10)
        val control=RankEngine.select(a,c,20261203,true);check(control.size==10);val more=RankEngine.select(a,c.copy(count=20),20261203);check(more.size==20&&more.take(10)==ts)
        println("${c.model} ${c.windows}: 10/10 distinct, overlap<=3, deterministic, frequencies correct, control=10")
    }
    val test=RankEngine.histogram(listOf(listOf(1,2,3,4,5,6),listOf(1,2,8,9,10,11),listOf(7,8,9,10,11,12)),new);check(test[6]==1&&test[2]==1&&test[0]==1&&test.sum()==3)
    println("OK: active50, duplicate/conflict, strict engine boundary, 4 models, result matching")
}
