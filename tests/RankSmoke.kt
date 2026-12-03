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
    val fixture="Ergebnisse vom Mittwoch, den 02.12.2026\n 6 8 11 20 26 36 Superzahl 5 Gezogene Reihenfolge 8 11 36 26 20 6 Spiel 77"
    val parsed=OfficialLatest.parse(fixture);check(parsed.date==LocalDate.of(2026,12,2)&&parsed.balls==listOf(6,8,11,20,26,36)&&parsed.sz==5)
    val nextOfficial=parsed.copy(date=DrawArchive.next(rows.last().date));val rolled=OfficialLatest.appendIfNext(rows,nextOfficial);check(rolled.size==50&&rolled.first()==rows[1]&&rolled.last()==nextOfficial);check(OfficialLatest.appendIfNext(rolled,nextOfficial)==rolled)
    check(runCatching{OfficialLatest.parse(fixture.replace("Superzahl 5","Superzahl X"))}.isFailure);check(runCatching{OfficialLatest.appendIfNext(rows,parsed.copy(date=DrawArchive.next(nextOfficial.date)))}.isFailure)
    println("OK: official text fixture, rolling 50, duplicate and gap rejection (not live HTTP)")
    val exactDraw=listOf(6,8,11,20,26,36)
    check((1..49).filter{isExactMatch(it,exactDraw)}==exactDraw)
    check(!isExactMatch(5,exactDraw)&&!isExactMatch(7,exactDraw)&&!isExactMatch(37,exactDraw))
    check((1..49).none{isExactMatch(it,emptyList())})
    check(!isExactMatch(1,listOf(49))&&!isExactMatch(49,listOf(1)))
    println("OK: exact matches only; adjacent numbers unmarked")
    for(c in Config.presets){
        val events=mutableListOf<GenerationStep>();val info=RankEngine.analyze(rows,c,events::add)
        check(info==RankEngine.analyze(rows,c));val chosen=RankEngine.select(info,c,20261203,progress=events::add)
        check(chosen==RankEngine.select(info,c,20261203));check(RankEngine.select(info,c,20261203,true,events::add)==RankEngine.select(info,c,20261203,true))
        val expected=mapOf("Ferestre și istoric de rang" to 11,"Analiză și scoruri pentru numere" to 49,"Model statistic · candidați unici" to c.candidates,"Clasificare candidați" to c.candidates,"Model statistic · selecție cu suprapunere limitată" to c.count,"Control aleatoriu · candidați unici" to c.candidates,"Control aleatoriu · selecție cu suprapunere limitată" to c.count)
        check(events.map{it.stage}.toSet()==expected.keys)
        for((stage,total) in expected){val e=events.filter{it.stage==stage};check(e.first().done==0&&e.last().done==total&&e.all{it.total==total&&it.done in 0..total}&&e.zipWithNext().all{(a,b)->a.done<=b.done})}
        val zones=info.associate{it.number to it.zone};check(chosen.flatMap{it.balls}.all{zones.getValue(it) in 0..2})
    }
    println("OK: actual progress events and unchanged selections for all 4 models")
    println("OK: active50, duplicate/conflict, strict engine boundary, 4 models, result matching")
    val new2=Draw(DrawArchive.next(new.date),listOf(7,8,9,10,11,12),2)
    val records=DrawZoneHistory.capture(rows,listOf(new2,new,new));check(records.size==2)
    for(c in Config.presets){val z1=RankEngine.analyze(rows,c).associate{it.number to it.zone};val z2=RankEngine.analyze(updated,c).associate{it.number to it.zone};check(records[0].models.getValue(c.model)==new.balls.map{z1.getValue(it)});check(records[1].models.getValue(c.model)==new2.balls.map{z2.getValue(it)});check(zoneCounts(new.balls,z1).sum()==6)}
    check(DrawZoneHistory.capture(rows,listOf(new2)).isEmpty()) // missing previous draw; no invented history
    check(DrawZoneHistory.capture(rows,listOf(rows.last())).isEmpty())
    val longIncoming=generateSequence(new){d->Draw(DrawArchive.next(d.date),d.balls,d.sz)}.take(55).toList();check(DrawZoneHistory.capture(rows,longIncoming).size==50)
    println("OK: historical zones use exactly 50 prior draws, chronological import, gaps unclassified, metadata bounded to 50")
}
