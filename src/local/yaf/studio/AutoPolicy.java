package local.yaf.studio;

// Local execution and disclosure are separate grants. Unknown tools never inherit either.
final class AutoPolicy {
    static boolean local(int mode,boolean remote,String tool){
        return mode==2&&!remote&&tool.matches("probe_runtime|check_program|apk_layout|apk_rebuild|apk_palette|apk_theme|apk_style|apk_import|apk_tree|apk_list|apk_plan|apk_patch|apk_manifest|apk_diff|apk_extract|apk_customize|handlers|apply_program|compute|filter|js|py|run|analyze|transform|write|patch|pack|apps|inspect|app_support|app_routes|photos|photo_filter|slideshow|cut_movie|movie|archive_info");
    }
    static boolean folder(int mode,boolean remote,String tree,String grant){
        return mode==2&&!remote&&!tree.isEmpty()&&tree.equals(grant);
    }
    static boolean input(int mode,boolean remote,boolean context,String tree,String grant,String tool,String path){
        return context&&folder(mode,remote,tree,grant)&&validInput(tool,path);
    }
    static boolean validInput(String tool,String path){
        if(path.length()>512||
           path.matches("(?s).*[\\p{Cntrl}\\p{Cf}:|\\\\].*"))return false;
        if(tool.equals("fs_list")&&path.equals("/shared"))return true;
        if(tool.equals("fs_list")||tool.equals("fs_stage")){
            if(!path.startsWith("/shared/"))return false;
            path=path.substring(8);
        }else if(!tool.equals("import_file"))return false;
        for(String part:path.split("/",-1))if(part.isEmpty()||part.startsWith("."))return false;
        return true;
    }
    static boolean appInfo(int mode,boolean remote,boolean consent,boolean enabled,String tool){
        return mode==2&&!remote&&consent&&enabled&&tool.matches("app_folders|text_handlers|apk_layout|apk_rebuild|apk_palette|apk_theme|apk_style|apk_import|apk_tree|apk_list|apk_plan|apk_patch|apk_manifest|apk_diff|apk_extract|apk_customize|apps|app_routes|inspect|handlers|app_support|public_search");
    }
    static boolean share(int mode,boolean remote,boolean consent,String tool){
        return mode==2&&!remote&&consent&&tool.matches("device_actions|probe_runtime|check_program|use_tool|register_tool|tool_catalog|outcomes|routes|cut_movie|photo_filter|slideshow|index|checkpoint|versions|version_diff|programs|apply_program|compute|filter|web_assets|web_slice|web_search|web_read|web_follow|web_find|web_download|web_get|web_save|environment|download|file_info|tree|grep|read|read_many|diff|write|patch|js|py|run|analyze|transform");
    }
}
