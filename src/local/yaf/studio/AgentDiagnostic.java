package local.yaf.studio;

import org.json.*;

/** One synthetic function, no project, chat history, device observations or arbitrary code. */
final class AgentDiagnostic extends AgentOrchestrator {
    interface Guard {void check()throws InterruptedException;}
    static final String RULES="Проверка связи. Вызови только studio.sample_numbers один раз без аргументов. "+
        "После получения чисел ответь только их суммой в виде десятичного целого числа.";
    private final Guard check;
    private final int left,right;
    private int calls;
    private String status;
    AgentDiagnostic(String model,Provider provider,Guard guard,int left,int right){
        super(model,null,provider);
        this.check=guard;this.left=left;this.right=right;
    }
    void guard()throws InterruptedException{check.check();}
    int turnLimit(){return 2;}
    void state(String text){}
    void save(String text){}
    void record(String text){}
    void outcome(String value){status=value;}
    boolean share(String name,String result){return calls==1&&name.equals("sample_numbers");}
    JSONArray schemas()throws JSONException{
        JSONObject schema=new JSONObject().put("type","object").put("properties",new JSONObject())
            .put("required",new JSONArray()).put("additionalProperties",false);
        JSONObject tool=new JSONObject().put("type","function").put("name","sample_numbers")
            .put("description","Получить два тестовых числа").put("strict",true).put("parameters",schema);
        return new JSONArray().put(new JSONObject().put("type","namespace").put("name","studio")
            .put("description","Тестовый инструмент").put("tools",new JSONArray().put(tool)));
    }
    String invoke(String name,JSONObject args)throws Exception{
        if(!name.equals("sample_numbers")||args.length()!=0||++calls!=1)
            throw new Failure("Неожиданный вызов в тесте.");
        return new JSONArray().put(left).put(right).toString();
    }
    String verify()throws Exception{
        String answer=run("Получи два числа через инструмент и сложи их.");
        if(calls!=1)throw new Failure("Модель не вызвала тестовый инструмент.");
        if(!"COMPLETED".equals(status)||!answer.trim().equals("Ответ модели • "+(left+right)))
            throw new Failure("Инструмент вызван, но ответ не прошёл проверку суммы.");
        return "Проверка GPT пройдена • "+model+"\nДва запроса, один вызов инструмента. "+
            "Сумма проверена на телефоне. Доступ к файлам, изображения и сборка APK не проверялись.";
    }
}
