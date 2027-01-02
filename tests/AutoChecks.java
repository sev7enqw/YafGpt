package local.yaf.studio;
import java.io.*;
import java.util.zip.*;
import org.json.*;

public class AutoChecks {
    static void check(boolean test){if(!test)throw new AssertionError();}
    public static void main(String[] args)throws Exception{
        for(String name:"check_program apk_layout apk_rebuild apk_palette apk_theme apk_style apk_import apk_extract apk_patch apk_customize apk_tree apk_diff apk_list apk_plan apk_manifest compute filter js run transform patch write pack photos inspect app_routes slideshow photo_filter".split(" ")){
            check(AutoPolicy.local(2,false,name));
            check(!AutoPolicy.local(2,true,name));
            check(!AutoPolicy.local(1,false,name));
            check(!AutoPolicy.local(0,false,name));
        }
        for(String name:"apk_export_build undo scene share_text share_result search_app view_result unknown".split(" "))
            check(!AutoPolicy.local(2,false,name));
        for(String name:"photos apps inspect archive_info movie list find ask app_support app_routes unknown".split(" "))
            check(!AutoPolicy.share(2,false,true,name));
        check(AutoPolicy.share(2,false,true,"check_program"));
        check(!AutoPolicy.share(2,false,false,"check_program"));
        check(!AutoPolicy.share(2,true,true,"check_program"));
        check(AutoPolicy.share(2,false,true,"read"));
        check(!AutoPolicy.share(2,true,true,"read"));
        check(!AutoPolicy.share(2,false,false,"read"));
        check(!AutoPolicy.share(1,false,true,"read"));
        for(String tool:"apk_layout apk_rebuild apk_palette apk_theme apk_style apps inspect app_support app_routes handlers public_search".split(" ")){
            check(AutoPolicy.appInfo(2,false,true,true,tool));
            check(!AutoPolicy.appInfo(2,true,true,true,tool));
            check(!AutoPolicy.appInfo(2,false,false,true,tool));
            check(!AutoPolicy.appInfo(2,false,true,false,tool));
            check(!AutoPolicy.appInfo(1,false,true,true,tool));
        }
        for(String tool:"provider_export share_result open photos unknown".split(" "))
            check(!AutoPolicy.appInfo(2,false,true,true,tool));
        check(AutoPolicy.input(2,false,true,"tree","tree","fs_list","/shared"));
        check(AutoPolicy.input(2,false,true,"tree","tree","fs_stage","/shared/docs/a.txt"));
        check(AutoPolicy.input(2,false,true,"tree","tree","import_file","docs/a.txt"));
        for(String path:new String[]{"/shared/../work","/shared/.private","/sharedX/docs","/apps","/photos/1","/shared//path","content://a"})
            check(!AutoPolicy.input(2,false,true,"tree","tree","fs_stage",path));
        for(String tool:new String[]{"fs_run","fs_send","provider_export","share_result","unknown"})
            check(!AutoPolicy.input(2,false,true,"tree","tree",tool,"/shared/demo"));
        check(!AutoPolicy.input(2,true,true,"tree","tree","fs_list","/shared"));
        check(!AutoPolicy.input(0,false,true,"tree","tree","fs_list","/shared"));
        check(!AutoPolicy.input(2,false,false,"tree","tree","fs_list","/shared"));
        check(!AutoPolicy.input(2,false,true,"new","old","fs_list","/shared"));
        System.out.println("PASS folder input grant, read and copy only, mount/path isolation, revoked tree, no remote access");
        check(AutoPolicy.folder(2,false,"tree","tree"));
        check(!AutoPolicy.folder(1,false,"tree","tree"));
        check(!AutoPolicy.folder(2,true,"tree","tree"));
        check(!AutoPolicy.folder(2,false,"tree","other"));
        check(!AutoPolicy.folder(2,false,"",""));
        ModelList m=new ModelList(new JSONObject("{models:[{slug:'small'},{slug:'big',supported_reasoning_levels:[{effort:'high'},{effort:'low'}]},{id:'private',visibility:'hide'}]}"));
        check(m.options.size()==2&&m.accepts("small")&&!m.accepts("small|low"));
        check(m.accepts("big|high")&&!m.accepts("big|xhigh")&&m.options.get("big").get(1).equals("low"));
        check(new ModelList(new JSONObject("{data:[{id:'m'}]}")).accepts("m|"));
        check(PublicSearch.url("images","x&host=bad").contains("x%26host%3Dbad"));
        try{PublicSearch.host("other");throw new AssertionError();}catch(IllegalArgumentException expected){}
        String found=PublicSearch.parse("articles",new JSONObject("{query:{search:[{title:'A',pageid:123,snippet:'<b>X</b>'}]}}"));
        check(found.contains("curid=123")&&!found.contains("<b>"));
        String media="{query:{pages:[{ns:6,pageid:42,title:'File:A.webm',imageinfo:[{url:'https://upload.wikimedia.org/wikipedia/commons/a/a0/A.webm',mime:'video/webm',size:30,extmetadata:{Artist:{value:'<b>Author</b>'}}}]}]}}";
        check(PublicSearch.url("videos","test").contains("generator=search"));
        check(PublicSearch.parse("videos",new JSONObject(media)).contains("Author"));
        check(!PublicSearch.parse("images",new JSONObject(media)).contains("fileUrl"));
        check(!PublicSearch.parse("videos",new JSONObject(media.replace("upload.wikimedia.org","example.org"))).contains("fileUrl"));
        File f=new File(args[0],"test.apk");
        try(ZipOutputStream zip=new ZipOutputStream(new FileOutputStream(f))){
            for(String name:new String[]{"AndroidManifest.xml","classes.dex","classes2.dex","lib/arm64-v8a/libtest.so","assets/test","res/a","../outside"}){
                zip.putNextEntry(new ZipEntry(name));zip.write(42);zip.closeEntry();
            }
        }
        JSONObject info=ArchiveInfo.inspect(f);
        check(info.getInt("entries")==7&&info.getInt("dexFiles")==2&&info.getBoolean("androidManifest"));
        check(info.getInt("nativeLibraries")==1&&info.getJSONArray("abis").getString(0).equals("arm64-v8a"));
        check(!new File(args[0],"outside").exists());
        System.out.println("PASS Auto access, consent boundaries, model list and effort, APK inventory, public search");
    }
}
