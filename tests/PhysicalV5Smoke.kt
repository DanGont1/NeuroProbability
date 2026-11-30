package com.neuroprobability
import java.io.File
import kotlin.math.*
fun main(){
    val source=File("app/src/main/physicalAssets/modern_ordered.csv").readText();val rows=OrderedArchive.parse(source);check(rows.size==404);check(rows.first().balls==listOf(21,46,8,25,1,37));check(rows.last().balls==listOf(15,27,10,35,45,13));check(OrderedArchive.csv(rows)==source);check(OrderedArchive.positions(rows).sumOf{it.sum()}==2424)
    check(runCatching{OrderedArchive.merge(rows,listOf(rows.first().copy(balls=rows.first().balls.reversed())))}.isFailure)
    val c=PhysicalConfig(maxSeconds=24.0)
    for(s in listOf(Scenario.IDENTICAL,Scenario.COMBINED)){
        val a=PhysicalEngine.simulate(s,2026,c);check(a.order.distinct().size==a.order.size&&a.order.size<=6);check(a.admissions>=a.order.size);check(a.captureTimes.zipWithNext().all{(x,y)->y-x>=c.pauseSeconds-1e-10});check(a.metrics.all{it.maxSpeed.isFinite()&&it.energy>=0&&it.distance>=0&&it.rotations>=0});check(a.residualPenetration.isFinite()&&a.residualPenetration>=0);check(a.residualViolations==0)
        val b=PhysicalEngine.simulate(s,2026,c,labels=(49 downTo 1).toList(),recordAudio=false);check(b.order==a.order.map{50-it});check(b.captureTimes==a.captureTimes);check(b.collisions==a.collisions);check(b.residualPenetration==a.residualPenetration);check(b.audit==a.audit)
        check(a.audit!!.residual.isFinite());check(a.audioEligible>=a.impacts.size);check(a.impacts.groupBy{floor(it.time).toInt()}.values.all{it.size<=1000});check(a.impacts.any{it.time>8});check(a.tracks.any{it.time>8});val wav=AcousticEngine.wave(a);check(String(wav.copyOfRange(0,4))=="RIFF"&&String(wav.copyOfRange(8,12))=="WAVE");check(wav.size==44+2*(a.elapsed*AcousticEngine.SAMPLE_RATE).toInt());val fft=AcousticEngine.fftSpectrum(a);check(fft.size==1025&&fft.all{it.second.isFinite()});check(fft.maxOf{it.second}==0.0)
        File("/tmp/np52-${s.name}.json").writeText(ResearchLab.simulationJson(a));File("/tmp/np52-${s.name}.wav").writeBytes(wav);println("$s: ${a.order}; times ${a.captureTimes}; raw mm ${a.maxPenetration*1000}; residual mm ${a.residualPenetration*1000}; violations ${a.residualViolations}; FFT bins ${fft.size}; audio ${a.impacts.size}/${a.audioEligible}; energy residual ${a.audit.residual}")
    }
    println("Physical V5.2 smoke OK (incomplete draws allowed)")
}
