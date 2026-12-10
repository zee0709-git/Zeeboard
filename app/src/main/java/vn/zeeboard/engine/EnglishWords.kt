package vn.zeeboard.engine

/**
 * Giữ nguyên từ tiếng Anh khi đang gõ tiếng Việt.
 *
 * Ba lớp, theo thứ tự ưu tiên:
 *  1. Ghi nhớ của người dùng (chạm chữ gợi ý trên thanh công cụ, hoặc bấm xoá để hoàn tác).
 *  2. Telex chuẩn, không có từ ngoại lệ: phím trùng một chữ Việt thì ra chữ Việt, gõ đôi phím dấu thì ra từ Anh
 *     (test -> tét, tesst -> test; trust -> trút, trusst -> trust; of -> ò, off -> of, offf -> off).
 *  3. Kết quả không phải âm tiết tiếng Việt (user -> ủe, we -> ưe) mà là từ tiếng Anh thì giữ chữ gốc.
 */
object EnglishWords {
    /** không phải ngoại lệ của Telex: "ưe", "ừii" không có trong tiếng Việt (lớp 3), chỉ là luật chung không nhận ra hai từ này */
    val BUILTIN: Set<String> = setOf("we", "wifi")

    /**
     * Từ tiếng Anh thông dụng: tự sửa không bao giờ đổi chúng sang chữ Việt (code -> coe, node -> noe...).
     * Không ảnh hưởng tới cách hiển thị khi gõ (chữ Việt trùng phím như "ban", "con" vẫn ra tiếng Việt).
     */
    val COMMON: Set<String> = """
about above account act action active add address admin after again age agent ago air album alert all allow also
always am an and android angle animal answer any api app apple apps april area arm army around art ask audio august
auto away baby back backup bad bag ball band bank bar base basic bass battery beach bear beat beauty bed beer before
begin best better big bike bill bird birthday bit black blank block blog blood blue board boat body bonus book boost
boot border boss both bottle bottom box boy brand bread break bridge bring brother brown browser budget bug build
bus business busy but button buy cable cache cake call camera camp can cancel cap car card care career case cash cat
catch cell center chain chair challenge chance change channel chart chat cheap check chef chicken child chip choose
city class clean clear click client clip clock close cloud club coach code coder codes coding coffee cold color
come comment common company config confirm connect contact content control cook cookie cool copy core corner cost
could count country course cover crash create credit cross crypto cup custom cut cute cycle daily dance dark data
date day dead deal dear debug december deep delete demo deploy design desk detail dev device dial diary die diet
different digital dinner direct disk display doc docs doctor document dog domain done door double down download
draft drama draw dream dress drink drive driver drop dry duck during each early earth easy eat edge edit editor
effect egg email empty end engine enjoy enter error event every exam example excel exit expert export eye face fact
fail fake fall false family fan fast father favorite feature february feed feel fight file files film filter final
find fine finish fire first fish fit fix flag flash flight floor flow flower fly focus folder follow font food foot
for force form format forum free fresh friday friend from front fruit full fun function game games garden gate gift
girl give glass global goal gold golf good google got graph great green group grow guest guide hack hair half hand
happy hard hash have head health hear heart hello help here hero high hold hole holiday home hope host hot hotel
hour house how hub human idea image import inbox index info input inside install into item january job join joke
july jump june just keep key kid kind king kiss kit kitchen know lab label lady land laptop large last late layer
layout lead learn leave left legal less let level life light like limit line link list live load local lock login
logo long look loop lose love low luck lunch mail main make man manager map march market master match max may
meal media meet meeting member memo memory menu message meta method middle mind mini minute mix mobile mode model
modem module moment monday money monitor month more morning most mother motor mouse move movie music must name
nano native nature need network never new news next nice night node none normal note notes nothing notice novel
november now number object october off office offline offset old online only open option order other out output
over owner pack page paint pair panel paper parent park part party pass password paste path pay peace pen people
per phone photo pick picture pin pink pipe pizza place plan plane play player please plus pocket point policy pool
pop popular port post power press price print private pro problem process product profile project promo proof
public pull push query queue quick quiz race radio rain random rate read ready real record red remote remove repeat
report request reset rest result return review rice rich ride right ring road robot rock role room root round row
rule run safe sale same save say scan school score screen script search season second secret security see seed
select self sell send senior september server service session set settings setup share sheet shift ship shoe shop
short show side sign silver simple single site size skin sky sleep slide slow small smart smile snow social soft
some song sorry sort sound source space speaker special speed sport spring staff stage stand star start state
status stay step stock stop store story stream street string strong student studio style submit success sugar sun
sunday super support sure sweet switch system table tag take talk task tax taxi team tech test text thank thanks
that the theme then thing think this thursday ticket time tip title today together token tool top topic total
touch tour town track trade train travel tree trend trip true trust try tuesday turn tutorial type under unit
update upload use user username value very video view village virus visit voice vote wait walk wall want war warm
wash watch water way web website wednesday week weekend welcome well what when where white who why wifi win window
wine winter wish with woman wood word work world worry write wrong yard year yellow yes yet young your zero zone zoom
tests posts costs lists gets sets lets cart chest was gas hex cheers seem seen soon boom wow poor miss chess access grass
""".trim().split(Regex("\\s+")).toSet()

    /**
     * Quyết định hiển thị: true = giữ nguyên phím đã gõ (tiếng Anh), false = bỏ dấu tiếng Việt.
     * [enMemory], [viMemory]: từ người dùng đã chọn (chữ thường).
     */
    fun keepLiteral(raw: String, enMemory: Set<String>, viMemory: Set<String>): Boolean {
        val low = raw.lowercase()
        if (low in viMemory) return false
        return low in enMemory || low in BUILTIN
    }

    /** từ ngắn hay dùng, từ điển không tính (xem [known]) */
    private val SHORT = "as is us his has was this thus yes of if or for her our car bar far war now how low row new saw law ad".split(' ').toSet()

    /** là từ tiếng Anh đã biết ([low] chữ thường). Từ 1-2 chữ trong từ điển toàn chữ viết tắt nên không tính. */
    fun known(low: String, enMemory: Set<String> = emptySet()): Boolean =
        low in enMemory || low in BUILTIN || low in COMMON || low in SHORT || (low.length >= 3 && EnglishDict.contains(low))

    /**
     * Chữ cần hiện cho chuỗi phím [raw]. Mọi chỗ (đang gõ, bấm cách, dấu câu, Enter) đều hỏi hàm này,
     * để chữ không tự đổi khi kết thúc từ.
     * [lit]: xem [VietEngine.render]. [atEnd]: từ đã gõ xong.
     */
    fun display(engine: VietEngine, raw: String, lit: Int, enMemory: Set<String>, viMemory: Set<String>, atEnd: Boolean): String {
        if (keepLiteral(raw, enMemory, viMemory)) return raw
        val t = engine.type(raw, lit)
        var v = t.text
        if (v == raw || !raw.all { it in 'a'..'z' || it in 'A'..'Z' }) return v
        val low = raw.lowercase()
        if (t.escaped) {
            // đã thoát dấu rồi thì phím dấu phía sau cũng là chữ thường, nếu ra từ tiếng Anh (dooor -> door, không phải dỏo).
            // Chữ Việt có "oo" (xooong, mooocs -> moóc) và chữ kéo dài (nhaaas -> nháa) không bị ảnh hưởng.
            val k = VietChars.stripTones(v).lowercase()
            if (!k.endsWith("oong") && !k.endsWith("ooc")) {
                val plain = engine.type(raw, lit, plainAfterEscape = true).text
                if (EnglishDict.hasPrefix(plain.lowercase()) || known(plain.lowercase(), enMemory)) v = plain
            }
            // đã thoát dấu trong từ tiếng Anh thì chữ w đầu từ cũng là w, không phải ư (warr -> war, warrrant -> warrant)
            if (low[0] == 'w' && v[0].lowercaseChar() == 'ư' &&
                (EnglishDict.hasPrefix(low) || EnglishDict.hasPrefix("w" + v.substring(1).lowercase()))) v = raw.substring(0, 1) + v.substring(1)
            val esc = v.lowercase()
            // gõ đôi phím dấu luôn là bỏ dấu, không có ngoại lệ cho từ có sẵn chữ đôi:
            // pass -> pas, passs -> pass; off -> of, offf -> off
            if (t.doubled) return v
            // phím dấu gặp lại sau chữ khác (tests, deepen): không phải gõ đôi, giữ từ tiếng Anh như đã gõ
            return if (atEnd) (if (known(low, enMemory) && !known(esc, enMemory)) raw else v)
                else if (EnglishDict.hasPrefix(low) && !EnglishDict.hasPrefix(esc)) raw else v
        }
        val key = VietChars.stripTones(v).lowercase()
        // chữ viết tắt không nguyên âm (đc, đt) là cố ý
        if (key.none { VietChars.isVowelBase(it) }) return v
        // "uơ" đứng cuối gõ bằng uow (thuowr): lúc đang gõ hiện "thưở" vì còn có thể là "thương", hết từ thì là "thuở"
        if (atEnd && (key == "thươ" || key == "hươ" || key == "khươ"))
            return v.replace('ư', 'u').replace('Ư', 'U')
        val complete = engine.isCompleteWord(raw, lit)
        if (complete && Syllable.toneAllowed(key, t.tone)) return v
        // Telex ra đầu một âm tiết Việt (caw -> că, law -> lă, baa -> bâ, misc -> míc): giữ chữ Việt như Telex chuẩn,
        // gõ đôi phím dấu mới ra từ Anh (caww -> caw). Chỉ chữ không thể là tiếng Việt (user -> ủe, hurt -> hủt) mới giữ từ Anh.
        if (Syllable.completions(key) > 0 && Syllable.toneAllowed(key, t.tone)) return v
        // không phải tiếng Việt (user -> ủe, hurt -> hủt) mà là từ tiếng Anh: hiện đúng ngay, không đợi dấu cách
        if (known(low, enMemory)) return raw
        // một chữ cái có dấu đứng riêng (ă, â) là cố ý
        if (v.length == 1) return v
        if (complete || engine.isStretchedWord(raw, lit) || low in viMemory) return v
        return if (atEnd && raw.length >= 3) raw else v
    }
}
