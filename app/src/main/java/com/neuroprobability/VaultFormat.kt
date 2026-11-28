package com.neuroprobability

import java.io.*
import java.util.zip.*

/** Portable, bounded, checksummed snapshot. Never extracts arbitrary paths. */
object VaultFormat {
    const val MAX_BYTES = 64 * 1024 * 1024
    private const val MANIFEST = "SHA256SUMS.txt"
    const val SETTINGS = "settings.json"
    fun allowed(name:String):Boolean = name == SETTINGS || Game.values().any { name in PortableState.names(it) } ||
        Regex("(?:history-)?generation-(EURO|LOTTO)-[0-9A-Za-z-]{1,100}\\.bin").matches(name)
    fun fingerprint(files:Map<String,ByteArray>):String = PortableState.digest(manifest(files).toByteArray(Charsets.UTF_8))
    private fun manifest(files:Map<String,ByteArray>) = files.toSortedMap().entries.joinToString("\n",postfix="\n") { (name,bytes)-> "${PortableState.digest(bytes)}  $name" }
    fun validate(files:Map<String,ByteArray>) {
        require(files.isNotEmpty() && files.size<=512 && files.keys.all(::allowed) && SETTINGS in files) { "Structură backup invalidă" }
        require(files.values.sumOf { it.size.toLong() }<=MAX_BYTES) { "Backup prea mare" }
        for(g in Game.values()) {
            val archive=Archive(g)
            files["draws-$g.csv"]?.let{archive.merge(archive.parse(it.toString(Charsets.UTF_8)))}
            files["agents-$g.bin"]?.let { val stream=it.inputStream();require(Engine.restore(stream).game==g && stream.available()==0) }
            files["sim-extra-$g.bin"]?.let { raw->
                val input=DataInputStream(raw.inputStream());val version=input.readInt();require(version in 1..3)
                val pool=ExtraPool(g);val n=input.readInt();require(n==0||n==pool.agents.size)
                val values=List(n){input.readInt()};val range=if(g==Game.EURO)1..12 else 0..9
                require(values.distinct().size==n&&values.all{it in range});pool.load(input);if(version>=2)pool.loadIds(input,version>=3);require(input.available()==0)
            }
            for((name,raw) in files) if(name=="lab-history-$g.bin"||name=="lab-live-$g.bin"||name.startsWith("generation-$g-")||name.startsWith("history-generation-$g-")){
                val stream=raw.inputStream();val l=Lab.restore(g,stream);require(stream.available()==0 && (l.target!=null)==l.engine.pending)
                require(l.lastDate==null || archive.draws.any{it.date==l.lastDate}) { "Istoricul nu corespunde arhivei: $name" }
                if(name=="lab-history-$g.bin"||name.startsWith("history-generation-$g-"))require(l.target==null)
            }
            val names=PortableState.names(g)
            if(names.all{it in files})PortableState.validate(g,names.associateWith{val b=files.getValue(it);PortableState.Entry(b,PortableState.digest(b))})
        }
    }
    fun write(files:Map<String,ByteArray>,output:OutputStream){
        validate(files)
        ZipOutputStream(output).use{z->for((name,bytes) in files.toSortedMap()){z.putNextEntry(ZipEntry(name));z.write(bytes);z.closeEntry()};z.putNextEntry(ZipEntry(MANIFEST));z.write(manifest(files).toByteArray(Charsets.UTF_8));z.closeEntry()}
    }
    fun read(input:InputStream):Map<String,ByteArray>{
        val entries=linkedMapOf<String,ByteArray>();var total=0L
        ZipInputStream(input).use{z->while(true){val e=z.nextEntry?:break;require(!e.isDirectory&&(allowed(e.name)||e.name==MANIFEST)&&e.name !in entries&&entries.size<513){"Fișier nepermis sau duplicat"};val out=ByteArrayOutputStream();val buf=ByteArray(8192);while(true){val n=z.read(buf);if(n<0)break;total+=n;require(total<=MAX_BYTES+65536L){"Backup prea mare"};out.write(buf,0,n)};entries[e.name]=out.toByteArray();z.closeEntry()}}
        val stored=entries.remove(MANIFEST)?:error("Lipsește manifestul SHA-256")
        require(stored.toString(Charsets.UTF_8)==manifest(entries)){"Amprentă SHA-256 neconformă"}
        validate(entries);return entries
    }
}
