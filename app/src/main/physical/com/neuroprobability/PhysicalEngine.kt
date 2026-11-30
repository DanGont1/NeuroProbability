package com.neuroprobability

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Random
import java.io.ByteArrayOutputStream
import kotlin.math.*

data class OrderedDraw(val date: LocalDate, val balls: List<Int>, val superzahl: Int) {
    init { require(date >= OrderedArchive.START && balls.size == 6 && balls.distinct().size == 6 && balls.all { it in 1..49 } && superzahl in 0..9) }
}
object OrderedArchive {
    val START = LocalDate.of(2023,1,18)
    const val HEADER = "date,ball_1,ball_2,ball_3,ball_4,ball_5,ball_6,superzahl"
    fun parse(text:String):List<OrderedDraw> {
        val lines=text.removePrefix("\uFEFF").lineSequence().filter{it.isNotBlank()}.toList()
        require(lines.isNotEmpty()) { "CSV gol" }
        val official=lines.first().trim().startsWith("Datum;")
        require(official || lines.first().trim()==HEADER) { "Antet CSV necunoscut" }
        val dates=sortedMapOf<LocalDate,OrderedDraw>()
        val pattern=Regex("\\d{2}\\.\\d{2}\\.\\d{4}")
        for(line in lines.drop(1)) {
            val p=line.split(if(official) ';' else ',').map{it.trim()}
            if(official && !pattern.matches(p[0])) { require((p[0]=="Datum" && p.getOrNull(2)=="Gewinnzahlen") || p[0].startsWith("Spieleinsätze") || p[0].startsWith("Alle Angaben") || p[0].isBlank()) { "Rând necunoscut: ${p[0]}" }; continue }
            val d=if(official) LocalDate.parse(p[0],DateTimeFormatter.ofPattern("dd.MM.uuuu")) else LocalDate.parse(p[0])
            if(d<START) continue
            require(p.size>=if(official) 11 else 8)
            val row=OrderedDraw(d,p.subList(if(official) 2 else 1,if(official) 8 else 7).map{it.toInt()},p[if(official)10 else 7].toInt())
            require(dates.put(d,row)==null) { "Dată duplicată: $d" }
        }
        require(dates.isNotEmpty()) { "Nu există extrageri moderne" }
        return dates.values.toList()
    }
    fun csv(rows:List<OrderedDraw>)=HEADER+"\n"+rows.joinToString("\n",postfix="\n"){(listOf(it.date.toString())+it.balls.map(Int::toString)+it.superzahl.toString()).joinToString(",")}
    fun merge(base:List<OrderedDraw>, incoming:List<OrderedDraw>):List<OrderedDraw> {
        val m=base.associateBy{it.date}.toMutableMap()
        for(row in incoming) { val old=m[row.date];require(old==null || old==row) { "Conflict de ordine / valori: ${row.date}" };m[row.date]=row }
        return m.values.sortedBy{it.date}
    }
    fun positions(rows:List<OrderedDraw>)=Array(49){n->IntArray(6){p->rows.count{it.balls[p]==n+1}}}
}

// Model DEM simplificat. Toate unitățile interne sunt SI. Parametrii nespecificați de producător sunt ipoteze.
private data class V(val x:Double=0.0,val y:Double=0.0,val z:Double=0.0) {
    operator fun plus(b:V)=V(x+b.x,y+b.y,z+b.z)
    operator fun minus(b:V)=V(x-b.x,y-b.y,z-b.z)
    operator fun times(s:Double)=V(x*s,y*s,z*s)
    fun dot(b:V)=x*b.x+y*b.y+z*b.z
    fun cross(b:V)=V(y*b.z-z*b.y,z*b.x-x*b.z,x*b.y-y*b.x)
    fun norm2()=dot(this)
    fun norm()=sqrt(norm2())
    fun unit()=this*(1.0/max(norm(),1e-12))
    fun rotated(omega:V,dt:Double):V { val angle=omega.norm()*dt;if(angle<1e-12)return this;val n=omega.unit();return this*cos(angle)+n.cross(this)*sin(angle)+n*(n.dot(this)*(1-cos(angle))) }
}
data class BallProfile(val id:Int,val mass:Double=.025,val radius:Double=.027,val elasticPa:Double=30e6,val friction:Double=.22,val restitution:Double=.70,val damping:Double=38.0,val eccentricity:Double=0.0) {
    init { require(id in 1..49 && mass in .020.. .030 && radius in .024.. .030 && elasticPa in 1e6..200e6 && friction in .0.. .8 && restitution in .1.. .95 && damping in 5.0..200.0 && eccentricity in 0.0.. .0002) }
    val density=mass/(4*PI*radius.pow(3)/3)
    val inertia=.4*mass*radius.pow(2) // scalar approximation about COM
    val resonance=sqrt(elasticPa/density)/(2*PI*radius) // aproximare modală, nu măsurătoare
}
enum class Scenario { IDENTICAL, MASS, DIAMETER, ELASTICITY, FRICTION, COMBINED, ECCENTRIC, COMBINED_ECCENTRIC }
data class PhysicalConfig(val rpm:Double=30.0,val mixingSeconds:Double=3.0,val maxSeconds:Double=60.0,val dt:Double=.00125,val gateRadius:Double=.085,val pauseSeconds:Double=.6) {
    init { require(rpm in 10.0..60.0 && mixingSeconds in 1.0..10.0 && maxSeconds in 10.0..180.0 && maxSeconds>mixingSeconds+6*pauseSeconds && dt in .000625.. .0025 && gateRadius in .040.. .095 && pauseSeconds in .2..1.0) }
}
data class Impact(val time:Double,val a:Int,val b:Int,val energy:Double,val impulse:Double,val frequency:Double,val damping:Double,val x:Double=0.0,val y:Double=0.0,val z:Double=0.0)
data class BallMetrics(val id:Int,val collisions:Int,val energy:Double,val maxSpeed:Double,val distance:Double=0.0,val rotations:Double=0.0,val nearGateSeconds:Double=0.0,val axisX:Double=0.0,val axisY:Double=0.0,val axisZ:Double=0.0,val eligibleEvents:Long=0,val eligibleEnergy:Double=0.0)
data class Track(val time:Double,val id:Int,val x:Double,val y:Double,val z:Double,val speed:Double,val channel:Boolean,val wx:Double=0.0,val wy:Double=0.0,val wz:Double=0.0,val axisX:Double=0.0,val axisY:Double=0.0,val axisZ:Double=0.0)
data class EnergyAudit(val initial:Double,val finalActive:Double,val captured:Double,val wallWork:Double,val contactDelta:Double,val dragDelta:Double,val residual:Double,val projectionDelta:Double=0.0,val integrationDelta:Double=0.0,val pairDelta:Double=0.0,val surfaceDelta:Double=0.0,val closureResidual:Double=0.0)
data class ModalBin(val id:Int,val frequencyHz:Int,val weightedImpactEnergy:Double)
data class SimResult(val scenario:Scenario,val seed:Long,val order:List<Int>,val captureTimes:List<Double>,val elapsed:Double,val collisions:Long,val impacts:List<Impact>,val metrics:List<BallMetrics>,val profiles:List<BallProfile>,val config:PhysicalConfig,val maxPenetration:Double,val residualPenetration:Double=0.0,val residualViolations:Int=0,val audioEligible:Long=0,val tracks:List<Track> = emptyList(),val audit:EnergyAudit?=null,val admissions:Int=0,val profileSeed:Long=2023,val modalBins:List<ModalBin> = emptyList()) { val completed get()=order.size==6 }
object PhysicalEngine {
    const val CHAMBER_RADIUS=.390
    fun profiles(scenario:Scenario, profileSeed:Long=2023):List<BallProfile> {
        val r=Random(profileSeed);val offsetRandom=Random(profileSeed xor 0x54A23L);val combined=scenario==Scenario.COMBINED||scenario==Scenario.COMBINED_ECCENTRIC
        return (1..49).map { id ->
            val m=r.nextDouble()*2-1;val d=r.nextDouble()*2-1;val e=r.nextDouble()*2-1;val f=r.nextDouble()*2-1
            BallProfile(id, .025*(1+if(scenario==Scenario.MASS||combined) .014*m else 0.0),.027*(1+if(scenario==Scenario.DIAMETER||combined) .014*d else 0.0),30e6*(1+if(scenario==Scenario.ELASTICITY||combined) .15*e else 0.0),.22*(1+if(scenario==Scenario.FRICTION||combined) .25*f else 0.0),.70*(1+if(scenario==Scenario.ELASTICITY||combined) .08*e else 0.0),eccentricity=if(scenario==Scenario.ECCENTRIC||scenario==Scenario.COMBINED_ECCENTRIC) .0001*offsetRandom.nextDouble() else 0.0)
        }
    }
    private class Body(val spec:BallProfile,var p:V,var v:V,var spin:V=V(),var active:Boolean=true,var hits:Int=0,var energy:Double=0.0,var maxSpeed:Double=0.0,var distance:Double=0.0,var rotations:Double=0.0,var nearGate:Double=0.0,var direction:V=V(1.0,0.0,0.0),var eligible:Long=0,var eligibleEnergy:Double=0.0) {
        val modalModes=AcousticEngine.MODES.map{(ratio,gain)->(spec.resonance*ratio/100).roundToInt()*100 to gain*gain}
        fun offset()=direction*spec.eccentricity
        fun arm(surface:V)=surface-offset()
        fun invMassAlong(arm:V,n:V)=1/spec.mass+arm.cross(n).norm2()/spec.inertia
    }
    fun simulate(scenario:Scenario,seed:Long,config:PhysicalConfig=PhysicalConfig(), profileSeed:Long=2023, labels:List<Int> = (1..49).toList(), recordAudio:Boolean=true, cancel:()->Boolean={false}):SimResult {
        require(labels.sorted()==(1..49).toList())
        val random=Random(seed)
        val specs=profiles(scenario,profileSeed).mapIndexed{i,p->p.copy(id=labels[i])}
        val locations=mutableListOf<V>()
        for(x in -3..3)for(y in -3..3)for(z in -3..3){val p=V(x*.065,y*.065,z*.065);if(p.norm()<.29)locations.add(p)}
        java.util.Collections.shuffle(locations,random)
        val bs=Array(49){i->Body(specs[i],locations[i],V(random.nextDouble()-.5,random.nextDouble()-.5,random.nextDouble()-.5)*.4)}
        val orientationRandom=Random(seed xor 0x67B21L);for(b in bs){val z=orientationRandom.nextDouble()*2-1;val theta=orientationRandom.nextDouble()*2*PI;val r=sqrt(1-z*z);b.direction=V(r*cos(theta),z,r*sin(theta))}
        val order=mutableListOf<Int>();val captureTimes=mutableListOf<Double>();val events=mutableListOf<Impact>(); var collisions=0L;var maxPen=0.0;var residual=0.0;var violations=0;var elapsed=0.0
        val omega=config.rpm*2*PI/60;val axis=V(omega,0.0,0.0); val gateY=-.320; val exitY=-.430
        var channel:Body?=null;var admissions=0
        val audio=java.util.PriorityQueue<Impact>(compareBy<Impact>{it.energy});var audioSecond=-1;var audioEligible=0L
        val tracks=mutableListOf<Track>();var nextTrack=0.0
        var wallWork=0.0;var contactDelta=0.0;var dragDelta=0.0;var capturedEnergy=0.0;var projectionDelta=0.0;var integrationDelta=0.0;var pairDelta=0.0;var surfaceDelta=0.0
        val modal=Array(50){sortedMapOf<Int,Double>()}
        fun kinetic(b:Body)=.5*b.spec.mass*b.v.norm2()+.5*b.spec.inertia*b.spin.norm2()
        fun mechanical(b:Body)=kinetic(b)+b.spec.mass*9.81*(b.p.y+b.offset().y+CHAMBER_RADIUS)
        val initialEnergy=bs.sumOf{mechanical(it)}
        fun flushAudio(){events.addAll(audio.sortedBy{it.time});audio.clear()}
        fun retain(e:Impact){val sec=floor(e.time).toInt();if(sec!=audioSecond){flushAudio();audioSecond=sec};if(audio.size<1000)audio.add(e)else if(e.energy>audio.peek().energy){audio.poll();audio.add(e)}}
        fun move(b:Body,p:V){projectionDelta+=b.spec.mass*9.81*(p.y-b.p.y);b.p=p}
        fun modalEvent(t:Double,a:Body,other:Int,energy:Double,j:Double){a.eligible++;a.eligibleEnergy+=energy;audioEligible++
            for((bin,gainSquared) in a.modalModes){val m=modal[a.spec.id];m[bin]=(m[bin]?:0.0)+energy*gainSquared}
            if(recordAudio)retain(Impact(t,a.spec.id,other,energy,j,a.spec.resonance,a.spec.damping,a.p.x,a.p.y,a.p.z))
        }
        fun impact(t:Double,a:Body,b:Body?,j:Double,energy:Double,surface:Int=0){
            if(j<=0)return; collisions++; a.hits++;a.energy+=energy*(if(b==null)1.0 else .5);if(b!=null){b.hits++;b.energy+=energy*.5}
            // Strongest 1000 eligible ball events per second; covers full run, not lossless audio.
            if(energy>2e-5){modalEvent(t,a,b?.spec?.id?:surface,energy*(if(b==null)1.0 else .5),j);if(b!=null)modalEvent(t,b,a.spec.id,energy*.5,j)}
        }
        fun surface(t:Double,b:Body,n:V,velocity:V,surfaceId:Int) {
            val contact=b.arm(n*(-b.spec.radius));val rel=b.v+b.spin.cross(contact)-velocity;val vn=rel.dot(n);if(vn>=0)return
            val j=-(1+b.spec.restitution)*vn/b.invMassAlong(contact,n)
            val tang=rel-n*vn;val jt=min(b.spec.friction*j,tang.norm()/b.invMassAlong(contact,tang.unit()))
            val before=kinetic(b);val impulse=n*j-tang.unit()*jt;b.v=b.v+impulse*(1/b.spec.mass);b.spin=b.spin+contact.cross(impulse)*(1/b.spec.inertia)
            wallWork+=impulse.dot(velocity);val delta=kinetic(b)-before;contactDelta+=delta;surfaceDelta+=delta
            impact(t,b,null,j,.5*vn*vn/b.invMassAlong(contact,n),surfaceId)
        }
        for(step in 1..ceil(config.maxSeconds/config.dt).toInt()) {
            if(step%50==0 && cancel())throw InterruptedException("Oprit")
            elapsed=step*config.dt
            // Hypothetical rotating lifters. Exact geometry of the actual machine is not available.
            val lifters=Array(4){k->val theta=omega*elapsed+k*PI/2;V(if(k%2==0) -.10 else .10,.307*cos(theta),.307*sin(theta))}
            var crossing:Body?=null;var fraction=2.0
            for(b in bs){if(!b.active)continue;val old=b.p;val beforeFree=mechanical(b);val oldOffset=b.offset();b.v=b.v+V(0.0,-9.81*config.dt,0.0);val preDrag=kinetic(b);b.v=b.v*exp(-.2*config.dt);b.spin=b.spin*exp(-.4*config.dt);val drag=kinetic(b)-preDrag;dragDelta+=drag;b.direction=b.direction.rotated(b.spin,config.dt).unit();b.p=b.p+b.v*config.dt+oldOffset-b.offset();integrationDelta+=mechanical(b)-beforeFree-drag;b.distance+=(b.p-old).norm();b.rotations+=b.spin.norm()*config.dt/(2*PI);if(b.p.y<-.26&&b.p.x*b.p.x+b.p.z*b.p.z<.12*.12)b.nearGate+=config.dt
                if(channel==null && old.y>gateY && b.p.y<=gateY && b.v.y<0){val f=(old.y-gateY)/(old.y-b.p.y);val at=old+(b.p-old)*f;val clearance=config.gateRadius-b.spec.radius;val time=elapsed-config.dt+f*config.dt;if(time>=config.mixingSeconds && (captureTimes.isEmpty()||time-captureTimes.last()>=config.pauseSeconds) && clearance>0 && at.x*at.x+at.z.pow(2)<=clearance*clearance && f<fraction){fraction=f;crossing=b}}
            }
            crossing?.let{channel=it;admissions++};if(channel?.let{it.p.y>gateY+.005}==true)channel=null
            fun boundaries(){for(b in bs){if(!b.active)continue
                if(b===channel && b.p.y<=gateY+.005){val radial=V(b.p.x,0.0,b.p.z);val lim=config.gateRadius-b.spec.radius;if(radial.norm()>lim){val n=radial.unit();move(b,V(n.x*lim,b.p.y,n.z*lim));surface(elapsed,b,n*(-1.0),V(),-2)};continue}
                val limit=CHAMBER_RADIUS-b.spec.radius;val l=b.p.norm();if(l>limit){val radial=b.p.unit();move(b,radial*limit);surface(elapsed,b,radial*(-1.0),axis.cross(radial*CHAMBER_RADIUS),0)}
                for(c in lifters){val delta=b.p-c;val rr=b.spec.radius+.038;val sq=delta.norm2();if(sq<rr*rr && sq>1e-16){val n=delta.unit();move(b,c+n*rr);surface(elapsed,b,n,axis.cross(c),-1)}}
            }
            }
            repeat(6){boundaries();for(i in 0..47){val a=bs[i];if(!a.active)continue;for(k in i+1..48){val b=bs[k];if(!b.active)continue
                val dx=b.p.x-a.p.x;val dy=b.p.y-a.p.y;val dz=b.p.z-a.p.z;val rr=a.spec.radius+b.spec.radius;val sq=dx*dx+dy*dy+dz*dz
                if(sq>=rr*rr||sq<1e-16)continue
                val dist=sqrt(sq);val n=V(dx/dist,dy/dist,dz/dist);val ia=1/a.spec.mass;val ib=1/b.spec.mass;val pen=rr-dist;maxPen=max(maxPen,pen)
                move(a,a.p-n*(pen*ia/(ia+ib)));move(b,b.p+n*(pen*ib/(ia+ib)))
                val ca=a.arm(n*a.spec.radius);val cb=b.arm(n*(-b.spec.radius));val rel=b.v+b.spin.cross(cb)-a.v-a.spin.cross(ca);val vn=rel.dot(n)
                if(vn<0){val j=-(1+min(a.spec.restitution,b.spec.restitution))*vn/(a.invMassAlong(ca,n)+b.invMassAlong(cb,n));val tang=rel-n*vn;val jt=min(min(a.spec.friction,b.spec.friction)*j,tang.norm()/(a.invMassAlong(ca,tang.unit())+b.invMassAlong(cb,tang.unit())));val before=kinetic(a)+kinetic(b);val impulse=n*j-tang.unit()*jt
                    a.v=a.v-impulse*ia;b.v=b.v+impulse*ib;a.spin=a.spin-ca.cross(impulse)*(1/a.spec.inertia);b.spin=b.spin+cb.cross(impulse)*(1/b.spec.inertia)
                    val delta=kinetic(a)+kinetic(b)-before;contactDelta+=delta;pairDelta+=delta
                    impact(elapsed,a,b,j,.5*vn*vn/(a.invMassAlong(ca,n)+b.invMassAlong(cb,n)))
                }
            }}}
            boundaries()
            var stepResidual=0.0
            for(i in bs.indices){val b=bs[i];if(!b.active)continue;b.maxSpeed=max(b.maxSpeed,b.v.norm());check(b.p.norm2().isFinite()&&b.v.norm2().isFinite()&&b.spin.norm2().isFinite()){"Instabilitate numerică"}
                if(b===channel && b.p.y<=gateY+.005){stepResidual=max(stepResidual,sqrt(b.p.x*b.p.x+b.p.z*b.p.z)+b.spec.radius-config.gateRadius)}else{stepResidual=max(stepResidual,b.p.norm()+b.spec.radius-CHAMBER_RADIUS)
                for(c in lifters)stepResidual=max(stepResidual,b.spec.radius+.038-(b.p-c).norm())}
                for(k in i+1 until bs.size){val a=bs[k];if(!a.active)continue;val rr=a.spec.radius+b.spec.radius;val dx=b.p.x-a.p.x;val dy=b.p.y-a.p.y;val dz=b.p.z-a.p.z;val sq=dx*dx+dy*dy+dz*dz;if(sq<rr*rr)stepResidual=max(stepResidual,rr-sqrt(sq))}
            }
            residual=max(residual,stepResidual);if(stepResidual>.001)violations++
            channel?.let{b->if(b.p.y<=exitY && b.v.y<0){capturedEnergy+=mechanical(b);b.active=false;order.add(b.spec.id);captureTimes.add(elapsed);channel=null}}
            if(recordAudio && elapsed>=nextTrack){for(b in bs)if(b.active)tracks.add(Track(elapsed,b.spec.id,b.p.x,b.p.y,b.p.z,b.v.norm(),b===channel,b.spin.x,b.spin.y,b.spin.z,b.direction.x,b.direction.y,b.direction.z));nextTrack+=1.0}
            if(order.size==6)break
        }
        flushAudio();val finalEnergy=bs.filter{it.active}.sumOf{mechanical(it)};val balance=finalEnergy+capturedEnergy-initialEnergy-contactDelta-dragDelta;val audit=EnergyAudit(initialEnergy,finalEnergy,capturedEnergy,wallWork,contactDelta,dragDelta,balance,projectionDelta,integrationDelta,pairDelta,surfaceDelta,balance-projectionDelta-integrationDelta)
        return SimResult(scenario,seed,order,captureTimes,elapsed,collisions,events,bs.map{BallMetrics(it.spec.id,it.hits,it.energy,it.maxSpeed,it.distance,it.rotations,it.nearGate,it.direction.x,it.direction.y,it.direction.z,it.eligible,it.eligibleEnergy)},specs,config,maxPen,residual,violations,audioEligible,tracks,audit,admissions,profileSeed,modal.flatMapIndexed{id,m->m.map{ModalBin(id,it.key,it.value)}})
    }
}
object AcousticEngine {
    const val SAMPLE_RATE=24000
    val MODES=listOf(1.0 to 1.0,1.73 to .25,2.41 to .12)
    private data class Excitation(val sample:Int,val amplitude:Double)
    fun wave(result:SimResult,seconds:Double=result.elapsed,ball:Int?=null):ByteArray {
        require(seconds>0 && seconds<=result.elapsed+1e-9 && (ball==null||ball in 1..49))
        val signal=DoubleArray((seconds*SAMPLE_RATE).toInt())
        for((id,group) in result.impacts.filter{ball==null||it.a==ball}.groupBy{it.a}) {
            val p=result.profiles.first{it.id==id};val excitations=group.flatMap{e->
                // Illustrative point microphone and image source; no measured chamber transfer function.
                val direct=sqrt(e.x*e.x+(e.y-.50).pow(2)+e.z*e.z);val reflected=sqrt(e.x*e.x+(e.y+1.28).pow(2)+e.z*e.z)
                listOf(Excitation(((e.time+direct/343)*SAMPLE_RATE).toInt(),sqrt(e.energy)*.3/(1+direct)),Excitation(((e.time+reflected/343)*SAMPLE_RATE).toInt(),sqrt(e.energy)*.3*.18/(1+reflected)))
            }.filter{it.sample<signal.size}.sortedBy{it.sample};if(excitations.isEmpty())continue
            val begin=excitations.first().sample;val end=min(signal.size,excitations.last().sample+SAMPLE_RATE/4)
            for((ratio,gain) in MODES){
                val f=(p.resonance*ratio).coerceIn(20.0,SAMPLE_RATE*.45);val decay=exp(-p.damping/SAMPLE_RATE);val c=decay*cos(2*PI*f/SAMPLE_RATE);val ss=decay*sin(2*PI*f/SAMPLE_RATE);var re=0.0;var im=0.0;var k=0
                for(i in begin until end){while(k<excitations.size&&excitations[k].sample<=i){re+=excitations[k].amplitude*gain;k++};signal[i]+=im;val nr=re*c-im*ss;im=re*ss+im*c;re=nr}
            }
        }
        // Illustrative fixed echoes only, not a measured room/chamber response.
        // Position-dependent synthetic direct and reflected paths already included above.
        val peak=signal.maxOfOrNull{abs(it)}?:0.0;val scale=if(peak>0) .9/peak else 0.0
        val out=ByteArrayOutputStream();fun s(v:String){out.write(v.toByteArray(Charsets.US_ASCII))};fun i(v:Int){repeat(4){out.write(v ushr (8*it) and 255)}};fun h(v:Int){repeat(2){out.write(v ushr (8*it) and 255)}}
        s("RIFF");i(36+signal.size*2);s("WAVEfmt ");i(16);h(1);h(1);i(SAMPLE_RATE);i(SAMPLE_RATE*2);h(2);h(16);s("data");i(signal.size*2);for(x in signal)h((x*scale*32767).roundToInt());return out.toByteArray()
    }
    fun fftSpectrum(result:SimResult,ball:Int?=null):List<Pair<Double,Double>> {
        val wav=wave(result,ball=ball);val n=2048;val step=n/2;val count=(wav.size-44)/2
        val powers=DoubleArray(n/2+1);var offset=0
        while(offset+n<=count){val re=DoubleArray(n){i->val at=44+2*(offset+i);val sample=((wav[at].toInt() and 255) or (wav[at+1].toInt() shl 8)).toShort().toDouble()/32768;sample*(.5-.5*cos(2*PI*i/(n-1)))};val im=DoubleArray(n)
            var j=0;for(i in 1 until n){var bit=n shr 1;while((j and bit)!=0){j=j xor bit;bit=bit shr 1};j=j xor bit;if(i<j){val v=re[i];re[i]=re[j];re[j]=v}}
            var len=2;while(len<=n){for(i in 0 until n step len)for(k in 0 until len/2){val angle=-2*PI*k/len;val a=i+k;val b=a+len/2;val x=re[b]*cos(angle)-im[b]*sin(angle);val y=re[b]*sin(angle)+im[b]*cos(angle);re[b]=re[a]-x;im[b]=im[a]-y;re[a]+=x;im[a]+=y};len*=2}
            for(i in powers.indices)powers[i]+=re[i]*re[i]+im[i]*im[i];offset+=step
        }
        val peak=powers.maxOrNull()?:0.0;if(peak<=0)return emptyList()
        return powers.indices.map{it*SAMPLE_RATE.toDouble()/n to 10*log10(max(1e-12,powers[it]/peak))}
    }
    fun spectrum(result:SimResult,ball:Int?=null):List<Pair<Int,Double>> {
        // Energy-weighted distribution of simulated modal frequencies, not FFT of a real recording.
        val bins=sortedMapOf<Int,Double>();for(e in result.modalBins){if(ball!=null&&e.id!=ball)continue;bins[e.frequencyHz]=(bins[e.frequencyHz]?:0.0)+e.weightedImpactEnergy};return bins.entries.map{it.key to it.value}
    }
}
