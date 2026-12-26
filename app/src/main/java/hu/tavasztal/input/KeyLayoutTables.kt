package hu.tavasztal.input

// A scripts/gen-keylayouts.py készíti az xrdp 0.10.6 (Apache-2.0) kiosztásfájljaiból; kézzel ne módosítsd.
internal object KeyLayoutTables {
    /** Az oszlopokhoz tartozó scancode-ok. */
    val CODES = intArrayOf(0x02, 0x03, 0x04, 0x05, 0x06, 0x07, 0x08, 0x09, 0x0A, 0x0B, 0x0C, 0x0D, 0x10, 0x11, 0x12, 0x13, 0x14, 0x15, 0x16, 0x17, 0x18, 0x19, 0x1A, 0x1B, 0x1E, 0x1F, 0x20, 0x21, 0x22, 0x23, 0x24, 0x25, 0x26, 0x27, 0x28, 0x29, 0x2B, 0x2C, 0x2D, 0x2E, 0x2F, 0x30, 0x31, 0x32, 0x33, 0x34, 0x35, 0x56)

    /** Windows-kiosztásazonosító → négy szint: sima, Shift, AltGr, Shift+AltGr. Szóköz: nincs közvetlen jel. */
    val TABLES: Map<Int, Array<String>> = mapOf(
        0x0409 to arrayOf( // en
            "1234567890-=qwertyuiop[]asdfghjkl;'`\\zxcvbnm,./<",
            "!@#\$%^&*()_+QWERTYUIOP{}ASDFGHJKL:\"~|ZXCVBNM<>?>",
            "1234567890-=qwertyuiop[]asdfghjkl;'`\\zxcvbnm,./|",
            "!@#\$%^&*()_+QWERTYUIOP{}ASDFGHJKL:\"~|ZXCVBNM<>?¦",
        ),
        0x0809 to arrayOf( // en-GB
            "1234567890-=qwertyuiop[]asdfghjkl;'`#zxcvbnm,./\\",
            "!\"£\$%^&*()_+QWERTYUIOP{}ASDFGHJKL:@¬~ZXCVBNM<>?|",
            "¹²³€½¾{[]}\\ @łe¶ŧ←↓→øþ  æßðđŋħ ĸł  | «»¢“”nµ · |",
            "¡⅛£¼⅜⅝⅞™±°¿ ΩŁE®Ŧ¥↑ıØÞ  Æ§ÐªŊĦ &Ł  | <>©‘’Nº×÷ ¦",
        ),
        0x040E to arrayOf( // hu
            "123456789öüóqwertzuiopőúasdfghjkléá0űyxcvbnm,.-í",
            "'\"+!%/=()ÖÜÓQWERTZUIOPŐÚASDFGHJKLÉÁ§ŰYXCVBNM?:_Í",
            "~ ^   `     \\|Ä¶ŧ–€Í„”÷×äđĐ[]ħíłŁ\$ß¬¤>#&@{}<;>*<",
            " ˇ ˘°˛ ˙´˝¨¸ΩŁE®Ŧ¥↑íØÞ  Ä§ÐªŊĦÍ&Ł¢ẞ¬ <>©‘’Nº×÷ >",
        ),
        0x0407 to arrayOf( // de
            "1234567890ß qwertzuiopü+asdfghjklöä #yxcvbnm,.-<",
            "!\"§\$%&/()=? QWERTZUIOPÜ*ASDFGHJKLÖÄ°'YXCVBNM;:_>",
            "¹²³¼½¬{[]}\\ @ł€¶ŧ←↓→øþ ~æſðđŋħ ĸł  ′’»«¢„“”µ·…–|",
            "¡⅛£¤⅜⅝⅞™±°¿ ΩŁ€®Ŧ¥↑ıØÞ ¯ÆẞÐªŊĦ &Ł  ″ ›‹©‚‘’º×÷—¦",
        ),
        0x0807 to arrayOf( // de-CH
            "1234567890' qwertzuiopü asdfghjklöä§\$yxcvbnm,.-<",
            "+\"*ç%&/()=? QWERTZUIOPè!ASDFGHJKLéà°£YXCVBNM;:_>",
            "|@#¼½¬¦¢]}  @ł€¶ŧ←↓→øþ[]æßðđŋħjĸł {¬}«»¢“”nµ · \\",
            "                                                ",
        ),
        0x040C to arrayOf( // fr
            "&é\"'(-è_çà)=azertyuiop \$qsdfghjklmù²*wxcvbn,;:!<",
            "1234567890°+AZERTYUIOP £QSDFGHJKLM%~µWXCVBN?./§>",
            "¹~#{[|`\\^@]}æ«€¶ŧ←↓→øþ ¤@ßðđŋħjĸłµ ¬ ł»¢“”n  · |",
            "                                                ",
        ),
        0x080C to arrayOf( // fr-BE
            "&é\"'(§è!çà)-azertyuiop \$qsdfghjklmù²µwxcvbn,;:=<",
            "1234567890°_AZERTYUIOP *QSDFGHJKLM%³£WXCVBN?./+>",
            "|@#¼½^{[{}\\ @ł€¶ŧ←↓→œþ[]æßðđŋħjĸł  ¬ «»¢“”n  · \\",
            "                                                ",
        ),
        0x100C to arrayOf( // fr-CH
            "1234567890' qwertzuiopè asdfghjkléà§\$yxcvbnm,.-<",
            "+\"*ç%&/()=? QWERTZUIOPü!ASDFGHJKLöä°£YXCVBNM;:_>",
            "|@#¼½¬¦¢]}  @ł€¶ŧ←↓→øþ[]æßðđŋħjĸł {¬}«»¢“”nµ · \\",
            "                                                ",
        ),
        0x0410 to arrayOf( // it
            "1234567890'ìqwertyuiopè+asdfghjklòà\\ùzxcvbnm,.-<",
            "!\"£\$%&/()=?^QWERTYUIOPé*ASDFGHJKLç°|§ZXCVBNM;:_>",
            "¹²³¼½¬{[]}`~@ł€¶ŧ←↓→øþ[]æßðđŋħ ĸł@#¬ «»¢“”ñµ · «",
            "¡  ⅛⅜⅝⅞™± ¿ ΩŁ¢®Ŧ¥↑ıØÞ{}Æ§ÐªŊĦ &Ł  ¦ <>©‘’Ñº× ÷»",
        ),
        0x040A to arrayOf( // es
            "1234567890'¡qwertyuiop +asdfghjklñ ºçzxcvbnm,.-<",
            "!\"·\$%&/()=?¿QWERTYUIOP *ASDFGHJKLÑ ªÇZXCVBNM;:_>",
            "|@#~½¬{[]}\\~@ł€¶ŧ←↓→øþ[]æßðđŋħjĸł~{\\}«»¢“”nµ · |",
            "                                                ",
        ),
        0x080A to arrayOf( // es-419
            "1234567890'¿qwertyuiop +asdfghjklñ{|}zxcvbnm,.-<",
            "!\"#\$%&/()=?¡QWERTYUIOP *ASDFGHJKLÑ[°]ZXCVBNM;:_>",
            "|@·~½¬{[]}\\ @ł€¶ŧ←↓→øþ  æßðđŋħ ĸł~ ¬ «»¢“”nµ · |",
            "¡⅛£\$⅜⅝⅞™±°¿ ΩŁ¢®Ŧ¥↑ıØÞ  Æ§ÐªŊĦ &Ł {¬}<>©‘’Nº×÷ ¦",
        ),
        0x0816 to arrayOf( // pt
            "1234567890'«qwertyuiop+ asdfghjklçº\\ zxcvbnm,.-<",
            "!\"#\$%&/()=?»QWERTYUIOP* ASDFGHJKLÇª| ZXCVBNM;:_>",
            "¹@£§½¬{[]}\\ @ł€¶ŧ←↓→øþ  æßðđŋħ ĸł  ¬ «»¢“”nµ · \\",
            "¡⅛£\$⅜⅝⅞™±°¿ ΩŁ¢®Ŧ¥↑ıØÞ  Æ§ÐªŊĦ &Ł  ¬ <>©‘’Nº×÷ \\",
        ),
        0x0416 to arrayOf( // pt-BR
            "1234567890-=qwertyuiop [asdfghjklç ']zxcvbnm,.;\\",
            "!@#\$% &*()_+QWERTYUIOP {ASDFGHJKLÇ \"}ZXCVBNM<>:|",
            "¹²³£¢¬{[]}\\§/?°®ŧ←↓→øþ´ªæßðđŋħ ĸł ~¬º«»©“”nµ · º",
            "¡½¾¼⅜¨⅞™±°¿ /?°®Ŧ¥↑ıØÞ` Æ§ÐªŊĦ &Ł ^¬º<>©‘’Nµ×÷  ",
        ),
        0x0405 to arrayOf( // cs
            "+ěščřžýáíé= qwertzuiopú)asdfghjklů§; yxcvbnm,.-\\",
            "1234567890% QWERTZUIOP/(ASDFGHJKL\"! 'YXCVBNM?:_|",
            "!@#\$%^&*{}\\ \\|€¶ŧ←↓→øþ[]~đĐ[]`'łŁ\$'`\\°#&@{}^<>*/",
            "            ΩŁE®Ŧ¥↑ıØÞ÷×Æ§ÐªŊĦ &Ł ß~|<>©‘’Nº×÷ ¦",
        ),
        0x0415 to arrayOf( // pl
            "1234567890-=qwertyuiop[]asdfghjkl;'`\\zxcvbnm,./<",
            "!@#\$%^&*()_+QWERTYUIOP{}ASDFGHJKL:\"~|ZXCVBNM<>?>",
            "≠²³¢€½§·«»– πœę©ß←↓→óþ  ąśðæŋ’ə…ł  ¬ żźć„”ńµ≤≥ |",
            "¡¿£¼‰∧≈¾±°— ΩŒĘ®™¥↑↔ÓÞ  ĄŚÐÆŊ•Ə Ł  ∨ ŻŹĆ‘“Ń∞×÷ ¦",
        ),
        0x0424 to arrayOf( // sl
            "1234567890'+qwertzuiopšđasdfghjklčć¸žyxcvbnm,.-<",
            "!\"#\$%&/()=?*QWERTZUIOPŠĐASDFGHJKLČĆ¨ŽYXCVBNM;:_>",
            "            \\|€¶ŧ←↓→øþ÷×æ„“[]ħ łł ß¸¤‘’¢@{}§<>—|",
            "~ˇ^˘°˛`˙'˝¨¸ΩŁ€®Ŧ¥↑ıØÞ  Æ»«ªŊĦ &Ł  ¨ »«©`'}º×÷–¦",
        ),
        0x0406 to arrayOf( // da
            "1234567890+ qwertyuiopå¨asdfghjklæø½'zxcvbnm,.-<",
            "!\"#¤%&/()=? QWERTYUIOPÅ^ASDFGHJKLÆØ§*ZXCVBNM;:_>",
            "¡@£\$€¥{[]}\\|@ł€®þ←↓→œþ ~ªßðđŋħjĸłøæ¶´«»©“”nµ · \\",
            "                                                ",
        ),
        0x0414 to arrayOf( // nb
            "1234567890+\\qwertyuiopå asdfghjkløæ|'zxcvbnm,.-<",
            "!\"#¤%&/()=? QWERTYUIOPÅ ASDFGHJKLØÆ§*ZXCVBNM;:_>",
            "¡@£\$½¥{[]}± @ł€®þ←↓→œπ  ªßðđŋħjĸł  ¦ «»©“”nµ …–½",
            "                                                ",
        ),
        0x041D to arrayOf( // sv
            "1234567890+ qwertyuiopå asdfghjklöä§'zxcvbnm,.-<",
            "!\"#¤%&/()=? QWERTYUIOPÅ ASDFGHJKLÖÄ½*ZXCVBNM;:_>",
            "¡@£\$€¥{[]}\\±@ł€®þ←↓→œþ  ªßðđŋħ ĸłøæ¶´«»©“”nµ · |",
            "¹²³¼¢⅝÷«»°¿¬ΩŁ¢®Þ¥↑ıŒÞ  º§ÐªŊĦ &ŁØÆ¾×<>©‘’Nº   ¦",
        ),
        0x040B to arrayOf( // fi
            "1234567890+ qwertyuiopå asdfghjklöä§'zxcvbnm,.-<",
            "!\"#¤%&/()=? QWERTYUIOPÅ ASDFGHJKLÖÄ½*ZXCVBNM;:_>",
            "¡@£\$€¥{[]}\\±@ł€®þ←↓→œþ  ªßðđŋħ ĸłøæ¶´«»©“”nµ · |",
            "¹²³¼¢⅝÷«»°¿¬ΩŁ¢®Þ¥↑ıŒÞ  º§ÐªŊĦ &ŁØÆ¾×<>©‘’Nº   ¦",
        ),
        0x0813 to arrayOf( // nl-BE
            "&é\"'(§è!çà)-azertyuiop \$qsdfghjklmù²µwxcvbn,;:=<",
            "1234567890°_AZERTYUIOP *QSDFGHJKLM%³£WXCVBN?./+>",
            "|@#¼½^{[{}\\ @ł€¶ŧ←↓→œþ[]æßðđŋħjĸł  ¬ «»¢“”n  · \\",
            "                                                ",
        ),
    )
}
