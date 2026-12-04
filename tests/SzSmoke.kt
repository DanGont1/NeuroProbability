package com.neuroprobability

import java.io.File
import java.time.LocalDate

fun main(){
    val path=File("app/src/main/assets/modern_ordered.csv")
    val rows=path.useLines{DrawArchive.parse(it)};check(rows.size==50&&rows.all{it.sz!=null})
    val target=DrawArchive.next(rows.last().date)
    val seed=20261203L
    for(c in Config.presets){
        val info=RankEngine.analyze(rows,c);val before=RankEngine.select(info,c,seed);val balls=before.map{it.balls};check(balls.size==c.count)
        val zones=info.associate{it.number to it.zone};val events=mutableListOf<GenerationStep>();val p=SzEngine.plan(rows,c,balls,zones,target,seed,progress=events::add)
        check(p.digits.groupingBy{it.zone}.eachCount()==mapOf(0 to 3,1 to 4,2 to 3));check(p.digits.sumOf{it.f50}==50)
        for(k in c.windows.indices)check(p.digits.sumOf{it.frequencies[k]}==c.windows[k])
        check(p.choices.size==10&&p.control.size==10&&p.cap==3&&p.requestedCap==3)
        check(p.choices.map{it.digit}.distinct().size>=4&&p.control.distinct().size>=4)
        check(p.choices.groupingBy{it.digit}.eachCount().values.all{it<=3})
        check(p.choices.all{it.shapeN>=8||it.shapeBonus==0.0});check(p.choices.all{it.dayN>=8||it.dayBonus==0.0})
        check(p.shapeSamples==50-c.windows.maxOrNull()!!);if(c.model=="NP-04")check(p.choices.all{it.shapeBonus==0.0&&it.shapeN==0})
        check(p==SzEngine.plan(rows,c,balls,zones,target,seed));check(before==RankEngine.select(RankEngine.analyze(rows,c),c,seed))
        check(events.filter{it.stage=="Superzahl · analiză separată"}.map{it.done}==listOf(0,10));check(events.filter{it.stage=="Superzahl · distribuție pe combinații"}.map{it.done}==(0..10).toList())
        val one=SzEngine.plan(rows,c.copy(count=1),balls.take(1),zones,target,seed,3);check(one.cap==1&&one.choices.size==1)
        val pair=SzEngine.plan(rows,c.copy(count=2),balls.take(2),zones,target,seed,3);check(pair.cap==1&&pair.choices.map{it.digit}.distinct().size==2)
        val many=List(100){i->Lcg(seed+i*173).sample()};val large=SzEngine.plan(rows,c.copy(count=100),many,zones,target,seed,3);check(large.cap==10&&large.choices.groupingBy{it.digit}.eachCount().values.all{it==10})
        println("${c.model}: 50 draws, frequency sums, color groups, cap, reproducible assignment and original six numbers unchanged; shape support ${p.shapeSamples}")
    }
    check(runCatching{SzEngine.analyze(rows.drop(1),listOf(25))}.isFailure)
    check(runCatching{SzEngine.analyze(rows+rows.last().copy(date=target),listOf(25))}.isFailure)
    check(runCatching{SzEngine.analyze(rows.dropLast(1)+rows.last().copy(sz=null),listOf(25))}.isFailure)
    val fixture=Draw(target,listOf(1,2,3,4,5,6),7)
    val tickets=listOf(listOf(1,2,7,8,9,10),listOf(1,2,3,8,9,10),listOf(1,2,3,4,9,10),listOf(1,2,3,4,5,6),listOf(11,12,13,14,15,16))
    check(SzEngine.histogram(tickets,listOf(7,7,7,6,7),fixture)==listOf(1,0,1,1,1,0,0))
    check(runCatching{SzEngine.histogram(tickets,listOf(7,7,7,6,7),fixture.copy(sz=null))}.isFailure)
    val c=Config.presets.first();val patterned=rows.map{d->d.copy(balls=listOf(1,2,3,4,5,6),sz=if(d.date.dayOfWeek==target.dayOfWeek)1 else 2)}
    val zone=RankEngine.analyze(patterned,c).associate{it.number to it.zone}
    val plan=SzEngine.plan(patterned,c,List(10){listOf(1,2,3,4,5,6)},zone,target,seed)
    check(plan.choices.any{it.digit==1&&it.dayBonus>0.0});check(plan.choices.all{it.shapeN==25});check(plan.choices.all{it.shapeBonus==0.0})
    println("OK: synthetic weekday association gated, identical F/C/R group with no excess yields zero bonus.")
    println("OK: strict 50, missing SZ rejected, no approximate hits, 2+SZ and 3+SZ counted separately.")
}
