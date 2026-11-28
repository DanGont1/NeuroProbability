package com.neuroprobability
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.util.zip.*
fun main(){
    val files=linkedMapOf(VaultFormat.SETTINGS to "{\"automaticLive\":false}".toByteArray())
    for(g in Game.values()){
        val a=Archive(g);val row=Draw(LocalDate.of(2026,1,1),(1..g.drawn).toSet(),if(g==Game.EURO)setOf(1,2)else setOf(0));a.merge(listOf(row))
        val engine=Engine(g);engine.simulate();val extra=ExtraPool(g);extra.propose(emptyList());extra.evaluate(row.extra)
        val historical=Lab(g);historical.step(row,emptyList());val live=Lab(g);live.prepare(row.date.plusDays(2),a.draws)
        files.putAll(PortableState.capture(g,a,engine,extra,row.extra,historical,live).mapValues{it.value.bytes})
        files["history-generation-$g-1-test.bin"]=ByteArrayOutputStream().also{historical.save(it)}.toByteArray()
    }
    val bytes=ByteArrayOutputStream().also{VaultFormat.write(files,it)}.toByteArray()
    val restored=VaultFormat.read(bytes.inputStream());check(restored.keys==files.keys);check(files.all{(k,v)->v.contentEquals(restored.getValue(k))});check(VaultFormat.fingerprint(files)==VaultFormat.fingerprint(restored))
    check(runCatching{VaultFormat.read(bytes.copyOf(20).inputStream())}.isFailure)
    fun malicious(name:String)=ByteArrayOutputStream().also{out->ZipOutputStream(out).use{z->z.putNextEntry(ZipEntry(name));z.write(byteArrayOf(0));z.closeEntry()}}.toByteArray()
    check(runCatching{VaultFormat.read(malicious("../bad").inputStream())}.isFailure)
    check(runCatching{VaultFormat.read(malicious(VaultFormat.SETTINGS).inputStream())}.isFailure)
    val corrupt=ByteArrayOutputStream();ZipInputStream(bytes.inputStream()).use{input->ZipOutputStream(corrupt).use{out->while(true){val entry=input.nextEntry?:break;val data=input.readBytes();out.putNextEntry(ZipEntry(entry.name));if(entry.name==VaultFormat.SETTINGS)data[0]=0;out.write(data);out.closeEntry()}}};check(runCatching{VaultFormat.read(corrupt.toByteArray().inputStream())}.isFailure)
    check(runCatching{VaultFormat.validate(files+ ("lab-history-EURO.bin" to byteArrayOf(1,2,3)))}.isFailure)
    println("VaultFormat smoke PASS: both games, generation, pending session, SHA-256, corruption, path traversal")
}
