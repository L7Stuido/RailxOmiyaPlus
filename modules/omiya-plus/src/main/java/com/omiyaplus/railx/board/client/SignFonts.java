package com.omiyaplus.railx.board.client;

import com.omiyaplus.railx.board.Fixture.Lettering;
import net.minecraft.client.Minecraft;
import net.neoforged.fml.loading.FMLPaths;
import java.awt.Font;
import java.nio.charset.Charset;

final class SignFonts {
    private static final Charset JAPANESE=Charset.forName("windows-31j");
    private static final java.util.Map<String,Font> available=new java.util.TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    private static final java.util.SortedSet<String> imported=new java.util.TreeSet<>();
    private static final Font CN_BOLD=bundled("source_han_bold.otf"),CN_LIGHT=bundled("source_han_light.otf"),JP=bundled("biz_udp_gothic_regular.ttf");
    private static Font bundled(String file){
        try(var in=SignFonts.class.getResourceAsStream("/assets/railxomiyaplus/sign_fonts/"+file)){
            return Font.createFont(Font.TRUETYPE_FONT,java.util.Objects.requireNonNull(in));
        }catch(Exception ex){throw new IllegalStateException("Missing bundled sign font "+file,ex);}
    }
    static {
        registerLocal(new Font[]{CN_BOLD,CN_LIGHT,JP});
        for(Font font:java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().getAllFonts())add(font);
        for(String family : new String[]{"MS Gothic","MS Mincho"})
            if(available.containsKey(family))imported.add(family);
        var dir=folder();
        if(java.nio.file.Files.isDirectory(dir))try(var paths=java.nio.file.Files.list(dir)){
            for(var path:paths.filter(SignFonts::accepts).sorted().toList()){
                try{registerLocal(Font.createFonts(path.toFile()));}
                catch(Exception ex){com.mojang.logging.LogUtils.getLogger().warn("Could not read sign font {}",path.getFileName(),ex);}
            }
        }catch(java.io.IOException ex){com.mojang.logging.LogUtils.getLogger().warn("Could not list sign fonts",ex);}
    }
    private static java.nio.file.Path folder(){
        return FMLPaths.GAMEDIR.get().resolve("railxomiyaplus/fonts");
    }
    static boolean accepts(java.nio.file.Path path){
        return path.getFileName().toString().toLowerCase(java.util.Locale.ROOT).matches(".*[.](ttf|otf|ttc)");
    }
    static java.util.List<String> choices(){return java.util.List.copyOf(imported);}
    private static void registerLocal(Font[] fonts){
        for(Font font:fonts){add(font);imported.add(font.getFontName(java.util.Locale.ENGLISH));}
    }
    static String importFile(java.nio.file.Path file)throws Exception{
        // AWT keeps File-backed fonts open for their lifetime on Windows.
        Font[] fonts;
        try(var input=java.nio.file.Files.newInputStream(file)){
            fonts=Font.createFonts(input);
        }
        for(Font font:fonts)com.omiyaplus.railx.board.BoardDesign.fontName(font.getFontName(java.util.Locale.ENGLISH));
        var dir=folder();
        java.nio.file.Files.createDirectories(dir);
        var digest=java.security.MessageDigest.getInstance("SHA-256");
        try(var in=new java.security.DigestInputStream(java.nio.file.Files.newInputStream(file),digest)){in.transferTo(java.io.OutputStream.nullOutputStream());}
        String ext=file.getFileName().toString().replaceFirst("^.*[.]","").toLowerCase(java.util.Locale.ROOT);
        var dest=dir.resolve(java.util.HexFormat.of().formatHex(digest.digest())+"."+ext);
        if(!java.nio.file.Files.exists(dest))java.nio.file.Files.copy(file,dest);
        registerLocal(fonts);BoardFaces.reset();return fonts[0].getFontName(java.util.Locale.ENGLISH);
    }
    static Font screen(String selection,int size){
        var base=available.getOrDefault("MS Gothic",JP).deriveFont((float)size);
        return override(selection,base);
    }
    static Font override(String name,Font fallback){
        if(name==null||name.isEmpty())return fallback;
        var font=available.get(name);return font==null?fallback:font.deriveFont(fallback.getSize2D());
    }
    private static void add(Font font){
        available.put(font.getFontName(java.util.Locale.ENGLISH),font);
        available.putIfAbsent(font.getFamily(java.util.Locale.ENGLISH),font);
    }
    static String chineseFamily(){
        for(String family:new String[]{"SF Pro SC","SF Pro Text SC","PingFang SC"})
            if(available.containsKey(family) || available.containsKey(family+" Regular") || available.containsKey(family+" Bold"))return family;
        return CN_BOLD.getFamily(java.util.Locale.ENGLISH);
    }
    static Font select(String text,Lettering choice,int style,int size){
        return select(text,choice,style,size,false);
    }
    static Font select(String text,Lettering choice,int style,int size,boolean light){
        if(choice==Lettering.AUTO){
            boolean kana=text.codePoints().anyMatch(c->Character.UnicodeScript.of(c)==Character.UnicodeScript.HIRAGANA
                ||Character.UnicodeScript.of(c)==Character.UnicodeScript.KATAKANA);
            boolean han=text.codePoints().anyMatch(c->Character.UnicodeScript.of(c)==Character.UnicodeScript.HAN);
            boolean simplified=text.codePoints().filter(c->Character.UnicodeScript.of(c)==Character.UnicodeScript.HAN)
                .anyMatch(c->!JAPANESE.newEncoder().canEncode(new String(Character.toChars(c))));
            boolean chineseUi=Minecraft.getInstance().getLanguageManager().getSelected().startsWith("zh");
            choice=!kana && han && (simplified||chineseUi)?Lettering.ZH:Lettering.JA;
        }
        if(choice!=Lettering.ZH)return available.getOrDefault("JNR_Font",JP).deriveFont(style,(float)size);
        String family=chineseFamily();
        if(family.equals(CN_BOLD.getFamily(java.util.Locale.ENGLISH)))return (light?CN_LIGHT:CN_BOLD).deriveFont((float)size);
        for(String suffix:light?new String[]{" Light"," Thin"," Regular"}:new String[]{" Bold"," Semibold"," Heavy"}){
            var font=available.get(family+suffix);
            if(font!=null)return font.deriveFont((float)size);
        }
        return available.getOrDefault(family,new Font(family,Font.PLAIN,1)).deriveFont(java.util.Map.of(
            java.awt.font.TextAttribute.WEIGHT,light?java.awt.font.TextAttribute.WEIGHT_LIGHT:java.awt.font.TextAttribute.WEIGHT_BOLD,
            java.awt.font.TextAttribute.SIZE,(float)size));
    }
    static void draw(java.awt.Graphics2D g,String text,float x,float y){
        if(!text.isEmpty())layout(g,text,g.getFont()).draw(g,x,y);
    }
    static java.awt.font.TextLayout layout(java.awt.Graphics2D g,String text,Font font){
        return layout(g.getFontRenderContext(),text,font);
    }
    static java.awt.font.TextLayout layout(java.awt.font.FontRenderContext context,String text,Font font){
        if(font.canDisplayUpTo(text)<0)return new java.awt.font.TextLayout(text,font,context);
        java.text.AttributedString run=new java.text.AttributedString(text);
        run.addAttribute(java.awt.font.TextAttribute.FONT,font);
        var fallback=new Font("Dialog",font.getStyle(),1).deriveFont(font.getSize2D());
        for(int i=0;i<text.length();){int cp=text.codePointAt(i),end=i+Character.charCount(cp);
            if(!font.canDisplay(cp)){
                Font substitute=fallback.canDisplay(cp)?fallback:CN_BOLD.deriveFont(font.getSize2D());
                run.addAttribute(java.awt.font.TextAttribute.FONT,substitute,i,end);
            }
            i=end;
        }
        return new java.awt.font.TextLayout(run.getIterator(),context);
    }
}
