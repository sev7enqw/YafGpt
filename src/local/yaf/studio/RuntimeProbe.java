package local.yaf.studio;

import org.json.*;

/** Measure the actual isolated runtime. No user source, imports by name or file inputs. */
final class RuntimeProbe {
    static final String[] JS={"JSON","Map","Set","BigInt","Uint8Array","TextEncoder","Intl","RegExp","URL","WebAssembly"};
    static final String[] PY={"json","re","math","struct","binascii","collections","itertools","array","random","hashlib"};
    static String code(boolean py){
        StringBuilder s=new StringBuilder(py?"print(6*7)\n":"print(6*7);\n");
        for(String name:py?PY:JS){
            if(py)s.append("try:\n import ").append(name).append("\n print(1)\nexcept Exception:\n print(0)\n");
            else s.append("print(typeof ").append(name).append("==='undefined'?0:1);\n");
        }
        return s.toString();
    }
    static String report(boolean py,LocalProgram.Result r)throws Exception{
        String[] bits=r.text.trim().split("\\s+"),names=py?PY:JS;
        if(r.code!=0||bits.length!=names.length+1||!bits[0].equals("42"))throw new java.io.IOException("runtime");
        JSONObject features=new JSONObject();
        for(int i=0;i<names.length;i++){
            if(!bits[i+1].matches("[01]"))throw new java.io.IOException("probe");
            features.put(names[i],bits[i+1].equals("1"));
        }
        return new JSONObject().put("runtime",py?"MicroPython":"QuickJS").put("arithmetic",true)
            .put(py?"importableModules":"availableGlobals",features)
            .put("scope","Presence only. Test the required method on an example.").toString();
    }
}
