package com.neuroprobability
import java.io.File
import java.time.LocalDate
fun main(args:Array<String>){
    val rows=EuroCore.parse(File(args[0]).readText());EuroCore.validBase(rows);check(rows.first().date==LocalDate.of(2026,6,9));check(rows.last().date==LocalDate.of(2026,11,27));check(rows.last().main==listOf(20,21,23,25,26));check(rows.last().extra==listOf(3,9));check(EuroCore.parse(EuroCore.csv(rows))==rows)
    val d=EuroDraw(EuroCore.next(rows.last().date),listOf(1,2,3,4,5),listOf(1,2));val m=EuroCore.evaluate(rows,d);check(m.size==4&&m.all{it.trials.size==13});check(m.all{it.main.size==50&&it.extra.size==12});for(a in m){check(a.main.sumOf{it.f50}==250);check(a.extra.sumOf{it.f50}==100);check(a.main.groupingBy{it.zone}.eachCount()==mapOf(0 to 16,1 to 18,2 to 16));check(a.extra.groupingBy{it.zone}.eachCount()==mapOf(0 to 4,1 to 4,2 to 4));for(t in a.trials){check(t.hits.sum()==10&&t.control.sum()==10&&t.evidence.size==10&&t.controls.size==10)}}
    check(m==EuroCore.evaluate(rows,d));check(EuroCore.eligible.size==12);check(EuroCore.category(EuroPair(d.main,d.extra),d)==17);check(EuroCore.parseOfficial("Ergebnisse vom Freitag, den 04.12.2026 16 22 23 42 49 1 5 Gezogene Reihenfolge")==EuroDraw(LocalDate.of(2026,12,4),listOf(16,22,23,42,49),listOf(1,5)));check(runCatching{EuroCore.evaluate(rows,d.copy(date=EuroCore.next(d.date)))}.isFailure);check(runCatching{EuroCore.parse("2026-12-04,1,1,3,4,5,1,2")}.isFailure);check(runCatching{EuroCore.validBase(rows.drop(1))}.isFailure);check(runCatching{EuroCore.parseOfficial("Ergebnisse 04.12.2026 16 22 23 42 49 1 5")}.isFailure)
    val archive="Friday, 04/12/2026 16 22 23 42 49+1 5 Tuesday, 01/12/2026 18 23 25 37 39 + 2 10 Friday, 27/11/2026 20 21 23 25 26+3 9"
    var rolling=rows
    val reserved=listOf(EuroDraw(LocalDate.of(2026,12,1),listOf(18,23,25,37,39),listOf(2,10)),EuroDraw(LocalDate.of(2026,12,4),listOf(16,22,23,42,49),listOf(1,5)))
    check(runCatching{EuroCore.evaluate(rolling,reserved.last())}.isFailure)
    for(expected in reserved){val target=EuroCore.next(rolling.last().date);val actual=EuroCore.parseArchive(archive,target);check(actual==expected);val plan=EuroCore.plan(rolling,target);check(plan.size==4&&plan.sumOf{it.trials.size}==52);check(plan==EuroCore.plan(rolling,target));val result=EuroCore.settle(plan,actual);check(result==EuroCore.evaluate(rolling,actual));for((m,settled) in plan.zip(result))for((t,u) in m.trials.zip(settled.trials))check(t.chosen.map{it.text()}==u.evidence.map{it.substringBefore(" · ")});check(result.sumOf{it.trials.size}==52);rolling=rolling.drop(1)+actual;EuroCore.validBase(rolling)}
    check(rolling.first().date==LocalDate.of(2026,6,16)&&rolling.last().date==LocalDate.of(2026,12,4));check(runCatching{EuroCore.parseArchive(archive,LocalDate.of(2026,12,8))}.isFailure)
    check(runCatching{EuroCore.parseArchive(archive+" Tuesday, 01/12/2026 1 2 3 4 5+1 2",LocalDate.of(2026,12,1))}.isFailure)
    println("PASS two historical rounds: 27 Nov -> 1 Dec -> 4 Dec; 50 rows each; 104 evaluations; missing and conflicting dates rejected")
    println("PASS EuroCore: 50 consecutive draws, 4x13 trials, 18 outcomes, 12 eligible, 520+520 samples, deterministic, frequencies, official parser fixture, invalid data and gaps rejected")
}
