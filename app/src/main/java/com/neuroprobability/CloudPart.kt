package com.neuroprobability

import org.json.JSONObject
internal data class CloudPart(val key:String,val fingerprint:String,val records:List<String>,val load:()->JSONObject){
    companion object {
        fun json(key:String,data:JSONObject,records:List<String> = emptyList()):CloudPart = CloudPart(key,hash(data.toString()),records.sorted()){data}
    }
}
