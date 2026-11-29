package com.neuroprobability
import java.io.File
import kotlin.math.abs
fun main(){
    val source=File("app/src/main/physicalAssets/modern_ordered.csv").readText();val rows=OrderedArchive.parse(source);check(rows.size==404);check(rows.first().balls==listOf(21,46,8,25,1,37));check(rows.last().balls==listOf(15,27,10,35,45,13));check(OrderedArchive.csv(rows)==source);check(OrderedArchive.positions(rows).sumOf{it.sum()}==2424);check(OrderedArchive.merge(rows,rows)==rows)
    check(runCatching{OrderedArchive.merge(rows,listOf(rows.first().copy(balls=rows.first().balls.reversed())))}.isFailure)
    val old="date,ball_1,ball_2,ball_3,ball_4,ball_5,ball_6,superzahl\n2022-01-05,1,2,3,4,5,6,0\n";check(runCatching{OrderedArchive.parse(old)}.isFailure)
    for(s in Scenario.values()){val p=PhysicalEngine.profiles(s);check(p.size==49);check(p.maxOf{it.mass}/p.minOf{it.mass}<1.03);check(p.maxOf{it.radius}/p.minOf{it.radius}<1.03);val a=PhysicalEngine.simulate(s,2026L);check(a.completed&&a.order.distinct().size==6);check(a.captureTimes.zipWithNext().all{(x,y)->y>x});check(a.metrics.all{it.maxSpeed.isFinite()&&it.energy>=0});println("$s: ${a.order}; ${a.collisions} contact impulses; ${a.impacts.size} audio events; penetration ${a.maxPenetration*1000} mm")
        if(s==Scenario.IDENTICAL||s==Scenario.COMBINED){val b=PhysicalEngine.simulate(s,2026,labels=(49 downTo 1).toList(),recordAudio=false);check(b.order==a.order.map{50-it});check(b.captureTimes==a.captureTimes);check(b.collisions==a.collisions)}
        if(s==Scenario.IDENTICAL){val b=PhysicalEngine.simulate(s,2026,recordAudio=false);check(b.order==a.order&&b.captureTimes==a.captureTimes);val wav=AcousticEngine.wave(a);check(String(wav.copyOfRange(0,4))=="RIFF"&&String(wav.copyOfRange(8,12))=="WAVE");check(wav.size>44);File("/tmp/np-v5-test.wav").writeBytes(wav);File("/tmp/np-v5-sim.json").writeText(ResearchLab.simulationJson(a))}
    }
    val r=ResearchLab.run(rows,2,2026,PhysicalConfig());check(r.rows.size==12&&r.rows.all{it.order.size==6});File("/tmp/np-v5-batch.json").writeText(ResearchLab.json(r));println("Physical V5 smoke OK")
}
