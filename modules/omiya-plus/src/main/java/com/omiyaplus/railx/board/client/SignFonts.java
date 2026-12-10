package com.omiyaplus.railx.board.client;

import com.omiyaplus.railx.board.Fixture.Lettering;
import net.minecraft.client.Minecraft;
import java.awt.Font;
import java.nio.charset.Charset;

final class SignFonts {
    private static final Charset JAPANESE=Charset.forName("windows-31j");
    static Font select(String text,Lettering choice,int style,int size){
        if(choice==Lettering.AUTO){
            boolean kana=text.codePoints().anyMatch(c->Character.UnicodeScript.of(c)==Character.UnicodeScript.HIRAGANA
                ||Character.UnicodeScript.of(c)==Character.UnicodeScript.KATAKANA);
            boolean han=text.codePoints().anyMatch(c->Character.UnicodeScript.of(c)==Character.UnicodeScript.HAN);
            boolean simplified=text.codePoints().filter(c->Character.UnicodeScript.of(c)==Character.UnicodeScript.HAN)
                .anyMatch(c->!JAPANESE.newEncoder().canEncode(new String(Character.toChars(c))));
            boolean chineseUi=Minecraft.getInstance().getLanguageManager().getSelected().startsWith("zh");
            choice=!kana && han && (simplified||chineseUi)?Lettering.ZH:Lettering.JA;
        }
        return new Font(choice==Lettering.ZH?"Microsoft YaHei":"JNR_Font",style,size);
    }
    static void draw(java.awt.Graphics2D g,String text,float x,float y){
        Font font=g.getFont();
        if(font.canDisplayUpTo(text)<0){g.drawString(text,x,y);return;}
        java.text.AttributedString run=new java.text.AttributedString(text);
        run.addAttribute(java.awt.font.TextAttribute.FONT,font);
        var fallback=new Font("Dialog",font.getStyle(),font.getSize());
        for(int i=0;i<text.length();){int cp=text.codePointAt(i),end=i+Character.charCount(cp);
            if(!font.canDisplay(cp))run.addAttribute(java.awt.font.TextAttribute.FONT,fallback,i,end);
            i=end;
        }
        g.drawString(run.getIterator(),x,y);
    }
}
