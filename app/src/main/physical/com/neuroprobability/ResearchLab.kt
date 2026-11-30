package com.neuroprobability

import java.util.Locale
import kotlin.math.*

data class BatchRow(val scenario:Scenario,val seed:Long,val order:List<Int>,val times:List<Double>,val elapsed:Double,val impulses:Long,val maxPenetration:Double,val residualPenetration:Double,val residualViolations:Int,val admissions:Int,val audit:EnergyAudit?)
data class BatchReport(val runs:Int,val seed:Long,val profileSeed:Long,val config:PhysicalConfig,val rows:List<BatchRow>,val actual:List<OrderedDraw>,val permutationControls:List<Boolean>)
object ResearchLab {
    fun run(actual:List<OrderedDraw>,runs:Int,seed:Long,config:PhysicalConfig,profileSeed:Long=2023,cancel:()->Boolean={false},progress:(Int,Int)->Unit={_,_->}):BatchReport {
        require(runs in 1..100);val out=mutableListOf<BatchRow>();val scenarios=Scenario.values()
        for(s in scenarios)for(i in 0 until runs){if(cancel())throw InterruptedException("Oprit");val r=PhysicalEngine.simulate(s,seed+i,config,profileSeed,recordAudio=false,cancel=cancel);out.add(BatchRow(s,r.seed,r.order,r.captureTimes,r.elapsed,r.collisions,r.maxPenetration,r.residualPenetration,r.residualViolations,r.admissions,r.audit));progress(out.size,runs*scenarios.size)}
        val controls=listOf(Scenario.IDENTICAL,Scenario.COMBINED).map{s->val a=out.first{it.scenario==s};val b=PhysicalEngine.simulate(s,seed,config,profileSeed,labels=(49 downTo 1).toList(),recordAudio=false,cancel=cancel);b.order==a.order.map{50-it} && b.captureTimes==a.times && b.collisions==a.impulses && b.residualPenetration==a.residualPenetration && b.residualViolations==a.residualViolations};check(controls.all{it}){"Control de permutare eșuat"};return BatchReport(runs,seed,profileSeed,config,out,actual.toList(),controls)
    }
    fun positions(orders:List<List<Int>>)=Array(49){n->IntArray(6){p->orders.count{it.getOrNull(p)==n+1}}}
    fun summary(r:BatchReport):String=buildString {
        appendLine("REAL: ${r.actual.size} extrageri; SIMULARE: ${r.runs} / scenariu")
        appendLine("Parametrii fizici ai simulării sunt ipotetici. Nu sunt estimări predictive.");appendLine("Control redenumire IDENTICAL / COMBINED: ${r.permutationControls.joinToString { if(it) "OK" else "FAIL" }}")
        val real=OrderedArchive.positions(r.actual);val realTotal=real.sumOf{it.sum()}.toDouble()
        for(s in Scenario.values()){val rows=r.rows.filter{it.scenario==s};val complete=rows.filter{it.order.size==6 && it.residualViolations==0};val p=positions(complete.map{it.order});val total=p.sumOf{it.sum()}.toDouble();val tv=if(total==0.0)Double.NaN else (0..48).sumOf{abs(p[it].sum()/total-real[it].sum()/realTotal)}/2
            appendLine("\n$s: ${rows.count{it.order.size==6}}/${rows.size} complete; ${complete.size} eligibile numeric; reziduu maxim ${"%.3f".format(rows.maxOf{it.residualPenetration}*1000)} mm; impulsuri medii ${rows.map{it.impulses}.average().toInt()}; distanță frecvențe TV=${if(tv.isFinite())String.format(Locale.US,"%.3f",tv) else "—"}")
            appendLine(if(complete.isEmpty()) "Top simulat: indisponibil (nicio rundă eligibilă)" else "Top simulat: "+(0..48).sortedByDescending{p[it].sum()}.take(6).joinToString{ "${it+1}(${p[it].sum()})" })
        }
        appendLine("TV folosește doar runde complete fără pași cu reziduu >1 mm. Excluderea poate introduce bias; nu calibra modelul pe TV. Pragul de 1 mm este diagnostic numeric ipotetic.")
    }
    private fun config(c:PhysicalConfig)="""{"rpm":${c.rpm},"mixing_seconds":${c.mixingSeconds},"max_seconds":${c.maxSeconds},"dt":${c.dt},"gate_radius_m":${c.gateRadius},"pause_seconds":${c.pauseSeconds},"gate_plane_y_m":-0.320,"channel_exit_y_m":-0.430,"gate_z_m":0,"solver_sweeps":6,"residual_threshold_m":0.001}"""
    private fun energy(a:EnergyAudit?)=if(a==null) "null" else """{"initial_j":${a.initial},"final_active_j":${a.finalActive},"captured_j":${a.captured},"wall_work_j":${a.wallWork},"contact_kinetic_delta_j":${a.contactDelta},"drag_delta_j":${a.dragDelta},"numerical_balance_residual_j":${a.residual}}"""
    private fun profile(p:BallProfile)="""{"id":${p.id},"mass_kg":${p.mass},"radius_m":${p.radius},"density_kg_m3":${p.density},"elastic_pa":${p.elasticPa},"friction":${p.friction},"restitution":${p.restitution},"resonance_hz":${p.resonance},"damping":${p.damping}}"""
    fun json(r:BatchReport)=buildString {
        append("""{"version":"5.2","model":"hypothetical_spherical_DEM_channel","predictive":false,"runs_per_scenario":${r.runs},"seed":${r.seed},"profile_seed":${r.profileSeed},"config":${config(r.config)},"permutation_controls_identical_combined":${r.permutationControls},"real_position_counts":[${OrderedArchive.positions(r.actual).joinToString(","){it.toList().toString()}}],"real_draws":[""")
        append(r.actual.joinToString(","){"""{"date":"${it.date}","order":${it.balls},"superzahl":${it.superzahl}}"""});append("],\"scenarios\":[")
        append(Scenario.values().joinToString(","){s->val rows=r.rows.filter{it.scenario==s};val p=positions(rows.filter{it.order.size==6 && it.residualViolations==0}.map{it.order});"""{"scenario":"$s","profiles":[${PhysicalEngine.profiles(s,r.profileSeed).joinToString(",",transform=::profile)}],"complete":${rows.count{it.order.size==6}},"eligible_complete":${rows.count{it.order.size==6 && it.residualViolations==0}},"position_counts":[${p.joinToString(","){it.toList().toString()}}],"runs":[${rows.joinToString(","){"""{"seed":${it.seed},"order":${it.order},"times_s":${it.times},"elapsed_s":${it.elapsed},"contact_impulses":${it.impulses},"max_penetration_m":${it.maxPenetration},"max_residual_m":${it.residualPenetration},"steps_residual_above_1mm":${it.residualViolations},"channel_admissions":${it.admissions},"energy_audit":${energy(it.audit)}}"""}}]}"""});append("]}")
    }
    fun trackCsv(r:SimResult)="time_s,id,x_m,y_m,z_m,speed_m_s,in_channel\n"+r.tracks.joinToString("\n"){"${it.time},${it.id},${it.x},${it.y},${it.z},${it.speed},${it.channel}"}
    fun simulationJson(r:SimResult)=buildString {
        append("""{"version":"5.2","model":"hypothetical_spherical_DEM_channel","predictive":false,"scenario":"${r.scenario}","seed":${r.seed},"config":${config(r.config)},"order":${r.order},"capture_times_s":${r.captureTimes},"elapsed_s":${r.elapsed},"contact_impulses":${r.collisions},"max_penetration_m":${r.maxPenetration},"max_residual_m":${r.residualPenetration},"steps_residual_above_1mm":${r.residualViolations},"channel_admissions":${r.admissions},"profile_seed":${r.profileSeed},"energy_audit":${energy(r.audit)},"audio_recorded":${r.tracks.isNotEmpty()},"audio_limit_seconds":${r.elapsed},"audio_min_impact_energy_j":0.00002,"audio_cap_per_second":1000,"audio_eligible_ball_events":${r.audioEligible},"audio_retained_ball_events":${r.impacts.size},"audio_dropped_ball_events":${r.audioEligible-r.impacts.size},"audio_selection":"strongest_per_second_not_lossless","audio_mode_ratios":[1.0,1.73,2.41],"illustrative_echo_delays_ms":[5,11],"profiles":[${r.profiles.joinToString(",",transform=::profile)}],"ball_metrics":[""")
        append(r.metrics.joinToString(","){"""{"id":${it.id},"contact_impulses":${it.collisions},"normal_impact_energy_j":${it.energy},"max_speed_m_s":${it.maxSpeed},"integrated_distance_m":${it.distance},"integrated_rotation_turns":${it.rotations},"near_gate_seconds":${it.nearGateSeconds}}"""});append("],\"audio_events\":[");append(r.impacts.joinToString(","){"""{"time_s":${it.time},"a":${it.a},"b":${it.b},"energy_j":${it.energy},"impulse_ns":${it.impulse},"frequency_hz":${it.frequency},"damping":${it.damping}}"""});append("]}")
    }
}
