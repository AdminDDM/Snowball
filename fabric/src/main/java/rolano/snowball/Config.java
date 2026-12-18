package rolano.snowball;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import net.fabricmc.loader.api.FabricLoader;

final class Config {
    private final Map<String,String> values=new HashMap<>();
    private final List<String> worlds=new ArrayList<>();
    static Config read() throws IOException {
        var path=FabricLoader.getInstance().getConfigDir().resolve("snowball.yml");
        try(var stream=Config.class.getResourceAsStream("/snowball-default.yml")) {
            if(stream==null) throw new IOException("Missing default config");
            var defaults=new String(stream.readAllBytes(),StandardCharsets.UTF_8);
            Files.createDirectories(path.getParent());
            if(!Files.exists(path)) Files.writeString(path,defaults, StandardOpenOption.CREATE_NEW);
            if(Files.size(path)>65536) throw new IOException("Snowball config exceeds 64 KiB");
            var config=new Config();
            config.parse(defaults); config.parse(Files.readString(path));
            return config;
        }
    }
    private void parse(String source) throws IOException {
        String group="";
        for(String line:source.split("\\R")) {
            String data=line.split("#",2)[0].strip();
            if(data.isEmpty()) continue;
            if(data.startsWith("- ") && group.equals("worlds")) { worlds.add(clean(data.substring(2))); continue; }
            int split=data.indexOf(':');
            if(split<1) throw new IOException("Snowball config: invalid entry "+data);
            String key=data.substring(0,split), value=data.substring(split+1).strip();
            if(!Character.isWhitespace(line.charAt(0))) {
                group=value.isEmpty()?key:"";
                if(key.equals("worlds")) {
                    worlds.clear();
                    if(!value.isEmpty() && !(value.startsWith("[") && value.endsWith("]"))) throw new IOException("worlds must be a list");
                    if(value.length()>2) for(String world:value.substring(1,value.length()-1).split(",")) worlds.add(clean(world));
                }
            } else if(group.isEmpty()) throw new IOException("Snowball config: unexpected indentation for "+key);
            if(!value.isEmpty()) values.put(group.isEmpty()?key:group+"."+key,value);
        }
    }
    private static String clean(String s) { return s.strip().replaceAll("^[\"']|[\"']$",""); }
    boolean getBoolean(String key) { return getBoolean(key,false); }
    boolean getBoolean(String key,boolean fallback) { return switch(values.getOrDefault(key,"")) { case "true" -> true; case "false" -> false; default -> fallback; }; }
    int getInt(String key,int fallback) { try { return Integer.parseInt(values.getOrDefault(key,"")); } catch(NumberFormatException e) { return fallback; } }
    double getDouble(String key,double fallback) { try { return Double.parseDouble(values.getOrDefault(key,"")); } catch(NumberFormatException e) { return fallback; } }
    List<String> getStringList(String key) { return key.equals("worlds")?List.copyOf(worlds):List.of(); }
}
