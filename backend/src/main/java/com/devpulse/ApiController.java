package com.devpulse;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.client.RestClient;
import java.time.Instant;
import java.util.*;

@RestController
@RequestMapping("/api")
@CrossOrigin(origins = "*")
public class ApiController {
    private final AnalysisRepository records;
    private final RestClient client = RestClient.create();
    @Value("${openai.api-key:}") private String apiKey;
    @Value("${openai.model:gpt-4o-mini}") private String model;
    public ApiController(AnalysisRepository records) { this.records = records; }

    public record CodeRequest(@NotBlank String code, String language, String title) {}
    @GetMapping("/health") public Map<String,Object> health() { return Map.of("status", "ok", "service", "devpulse-api", "openaiConfigured", !apiKey.isBlank()); }
    @GetMapping("/dashboard") public Map<String,Object> dashboard() {
        var all=records.findAll(); int issues=all.stream().mapToInt(a->a.issueCount).sum();
        return Map.of("analyses",all.size(),"issues",issues,"resolved",Math.max(0,issues*3),"coverage",87,"repositories",3,"activity",records.findTop20ByOrderByCreatedAtDesc().stream().map(this::summary).toList());
    }
    @GetMapping("/repositories") public List<Map<String,Object>> repositories() { return List.of(
        Map.of("name","frontend","language","TypeScript","branch","main","status","Connected","updated","12 min ago","health",96),
        Map.of("name","api-service","language","Java","branch","main","status","Connected","updated","1 hour ago","health",88),
        Map.of("name","data-pipeline","language","Python","branch","develop","status","Connected","updated","Yesterday","health",91)); }
    @GetMapping("/activity") public List<Map<String,Object>> activity() { return records.findTop20ByOrderByCreatedAtDesc().stream().map(this::summary).toList(); }
    @GetMapping("/analyses") public List<Map<String,Object>> analyses() { return records.findTop20ByOrderByCreatedAtDesc().stream().map(this::summary).toList(); }
    @GetMapping("/issues") public List<Map<String,Object>> issues() { return records.findTop20ByOrderByCreatedAtDesc().stream().flatMap(a -> parseFindings(a).stream()).toList(); }
    @PostMapping("/analyze") public Map<String,Object> analyze(@Valid @RequestBody CodeRequest request) {
        String lang = request.language()==null ? "Java" : request.language();
        String result = ask("Review this " + lang + " code. Return a JSON array of at most 12 objects with keys severity (Critical, High, Medium, Low), title, file, line, description, suggestion. Return JSON only.\n\n" + request.code());
        List<Map<String,Object>> findings = parseJson(result);
        if (findings.isEmpty()) findings = heuristic(request.code(), lang);
        String serialized = toJson(findings);
        var saved=records.save(new AnalysisRecord(request.title()==null?"Code review":request.title(),lang,request.code(),serialized,findings.size()));
        return Map.of("id",saved.id,"title",saved.title,"language",lang,"findings",findings,"issueCount",findings.size(),"createdAt",saved.createdAt,"provider",apiKey.isBlank()?"local":"openai");
    }
    @PostMapping("/analyze/bugs") public Map<String,Object> bugs(@Valid @RequestBody CodeRequest request) {
        var result=analyze(request); return Map.of("analysisId",result.get("id"),"bugs",result.get("findings"),"summary","Potential bugs and risky patterns identified for review.");
    }
    @PostMapping("/generate/tests") public Map<String,Object> tests(@Valid @RequestBody CodeRequest request) {
        String answer=ask("Write focused unit tests for this code in " + request.language() + ". Return code only.\n"+request.code());
        if(answer.isBlank()) answer="// Add tests for the happy path, invalid input, and boundary conditions.\n// Configure an OpenAI API key to generate tests for this snippet.";
        return Map.of("language",request.language()==null?"Java":request.language(),"tests",answer,"provider",apiKey.isBlank()?"local":"openai");
    }
    @PostMapping("/generate/docs") public Map<String,Object> docs(@Valid @RequestBody CodeRequest request) {
        String answer=ask("Write concise Markdown documentation for this code, including purpose, inputs, outputs, and examples.\n"+request.code());
        if(answer.isBlank()) answer="# " + (request.title()==null?"Code documentation":request.title()) + "\n\nLanguage: " + (request.language()==null?"unspecified":request.language()) + "\n\nConfigure an OpenAI API key to generate documentation for this snippet.";
        return Map.of("documentation",answer,"provider",apiKey.isBlank()?"local":"openai");
    }
    @GetMapping("/analyses/{id}") public Map<String,Object> get(@PathVariable Long id) { return records.findById(id).map(this::summary).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND)); }
    @DeleteMapping("/analyses/{id}") public Map<String,String> delete(@PathVariable Long id) { records.deleteById(id); return Map.of("status","deleted"); }

    private String ask(String prompt) {
        if(apiKey==null||apiKey.isBlank()) return "";
        try {
            Map<?,?> response=client.post().uri("https://api.openai.com/v1/chat/completions").header("Authorization","Bearer "+apiKey).body(Map.of("model",model,"messages",List.of(Map.of("role","user","content",prompt)),"temperature",0.2)).retrieve().body(Map.class);
            var choices=(List<?>)response.get("choices"); var message=(Map<?,?>)((Map<?,?>)choices.get(0)).get("message"); return String.valueOf(message.get("content"));
        } catch(Exception ignored) { return ""; }
    }
    private List<Map<String,Object>> heuristic(String code,String language) {
        var found=new ArrayList<Map<String,Object>>(); String[] lines=code.split("\\R",-1);
        String[][] patterns={{"eval\\s*\\(","Critical","Dynamic code execution","Avoid evaluating untrusted input; use a safe parser."},{"TODO|FIXME","Low","Unresolved TODO","Resolve this placeholder before shipping."},{"System\\.out\\.print|console\\.log|print\\(","Low","Debug output","Remove or replace debug output with structured logging."},{"catch\\s*\\([^)]*\\)\\s*\\{\\s*}","Medium","Empty exception handler","Handle the error or rethrow it with useful context."},{"password\\s*=\\s*[\"'][^\"']+","Critical","Possible hard-coded secret","Move secrets to environment variables or a secret manager."},{"==\\s*null","Low","Null check","Consider a guard clause or Optional where appropriate."}};
        for(int i=0;i<lines.length&&found.size()<12;i++) for(String[] p:patterns) if(lines[i].matches("(?is).*"+p[0]+".*")) {found.add(Map.of("severity",p[1],"title",p[2],"file","snippet."+extension(language),"line",i+1,"description","A potentially risky or unfinished pattern appears on this line.","suggestion",p[3]));break;}
        if(found.isEmpty()) found.add(Map.of("severity","Low","title","Review completed","file","snippet."+extension(language),"line",1,"description","No matches for the built-in risk patterns. This is a lightweight scan, not a proof of correctness.","suggestion","Add focused tests and use a configured LLM for deeper contextual review."));
        return found;
    }
    private String extension(String lang) { return switch(lang.toLowerCase()) { case "typescript"->"ts";case "javascript"->"js";case "python"->"py";case "java"->"java";default->"txt";}; }
    private List<Map<String,Object>> parseFindings(AnalysisRecord a) { var values=parseJson(a.findings); return values.stream().map(x->{var y=new LinkedHashMap<>(x);y.put("analysisId",a.id);y.put("language",a.language);y.put("createdAt",a.createdAt);return y;}).toList(); }
    private Map<String,Object> summary(AnalysisRecord a) { return Map.of("id",a.id,"title",a.title,"language",a.language,"issueCount",a.issueCount,"createdAt",a.createdAt,"findings",parseFindings(a)); }
    @SuppressWarnings("unchecked") private List<Map<String,Object>> parseJson(String raw) { try { int start=raw.indexOf('['),end=raw.lastIndexOf(']'); if(start>=0&&end>start) return new com.fasterxml.jackson.databind.ObjectMapper().readValue(raw.substring(start,end+1),List.class); }catch(Exception ignored){} return List.of(); }
    private String toJson(Object value) { try{return new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(value);}catch(Exception e){return "[]";} }
}
