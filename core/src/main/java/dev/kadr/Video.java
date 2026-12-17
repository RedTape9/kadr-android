package dev.kadr;
import java.util.List;
public record Video(String uri,String title,long position,long duration,boolean favorite,List<Long> marks) {}
