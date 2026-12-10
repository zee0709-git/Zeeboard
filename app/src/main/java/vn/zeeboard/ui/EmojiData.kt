package vn.zeeboard.ui

import vn.zeeboard.engine.VietChars

/** Emoji (hiển thị bằng font emoji của máy) kèm tên tiếng Việt tự soạn để tìm kiếm. */
object EmojiData {
    class Emoji(val ch: String, val name: String, val keys: String) {
        val search: String = VietChars.toAscii("$name $keys")
    }

    class Category(val icon: String, val title: String, val items: List<Emoji>)

    /** do bàn phím đặt: font của máy này có vẽ được emoji không (null = không kiểm tra) */
    @Volatile var glyphCheck: ((String) -> Boolean)? = null

    private fun parse(block: String): List<Emoji> = block.trim().lines().mapNotNull { line ->
        val p = line.trim().split('|')
        if (p.size < 2) null else Emoji(p[0].trim(), p[1].trim(), p.getOrElse(2) { "" }.trim())
    }.filter { e ->
        // bỏ emoji mới mà máy người nhận có thể hiện ô vuông, và emoji máy này không vẽ được
        EmojiCompat.safe(e.ch) && (glyphCheck?.invoke(e.ch) ?: true)
    }

    // danh sách lọc theo mức tương thích đang chọn; đổi mức thì dựng lại
    private var cacheLevel = -1
    private var cacheCats: List<Category> = emptyList()
    private var cacheAll: List<Emoji> = emptyList()

    private fun ensure() {
        val l = EmojiCompat.level
        if (l == cacheLevel) return
        cacheCats = listOf(
            Category("😀", "Mặt cười và cảm xúc", parse(SMILEYS + "\n" + SMILEYS_NEW)),
            Category("👋", "Cử chỉ và con người", parse(PEOPLE + "\n" + PEOPLE_NEW)),
            Category("🐶", "Động vật và thiên nhiên", parse(NATURE + "\n" + NATURE_NEW)),
            Category("🍜", "Đồ ăn và thức uống", parse(FOOD + "\n" + FOOD_NEW)),
            Category("⚽", "Hoạt động và du lịch", parse(ACTIVITY + "\n" + ACTIVITY_NEW)),
            Category("💡", "Đồ vật", parse(OBJECTS + "\n" + OBJECTS_NEW)),
            Category("❤️", "Biểu tượng", parse(SYMBOLS + "\n" + SYMBOLS_NEW)),
        )
        cacheAll = cacheCats.flatMap { it.items }
        cacheLevel = l
    }

    val categories: List<Category> get() { ensure(); return cacheCats }

    val all: List<Emoji> get() { ensure(); return cacheAll }

    // ---- emoji mới (Emoji 14.0 – 16.0): chỉ hiện khi mức tương thích cho phép ----
    private const val SMILEYS_NEW = """
🫠|mặt tan chảy|tan chảy ngại xấu hổ nóng
🫡|mặt chào kiểu quân đội|chào vâng rõ
🫢|mặt che miệng mở mắt|bất ngờ ngạc nhiên
🫣|mặt nhìn trộm qua kẽ tay|sợ hãi ngại nhìn trộm
🫤|mặt miệng méo|không chắc thất vọng
🥹|mặt cố nén nước mắt|cảm động xúc động biết ơn rưng rưng
🫥|mặt nét đứt|vô hình ẩn mình
🫨|mặt rung lắc|run sốc chấn động
🙂‍↔️|lắc đầu|không từ chối
🙂‍↕️|gật đầu|có đồng ý vâng
🫩|mặt có quầng thâm mắt|mệt mỏi buồn ngủ thức khuya
🫦|cắn môi|lo lắng ngại
"""

    private const val PEOPLE_NEW = """
🫰|tay bắn tim|tim yêu
🫵|chỉ vào bạn|bạn đấy
🫱|tay hướng phải|tay
🫲|tay hướng trái|tay
🫳|tay úp xuống|tay
🫴|tay ngửa lên|tay xin mời
🫷|tay đẩy sang trái|dừng đẩy
🫸|tay đẩy sang phải|dừng đẩy
🫃|đàn ông mang bầu|bầu bụng
🫄|người mang bầu|bầu bụng
🫅|người đội vương miện|vua hoàng gia
🧌|quỷ lùn|troll
🫆|dấu vân tay|vân tay
🚶‍➡️|người đi bộ sang phải|đi bộ
🏃‍➡️|người chạy sang phải|chạy
"""

    private const val NATURE_NEW = """
🪸|san hô|biển
🪷|hoa sen|sen
🪹|tổ chim trống|tổ
🪺|tổ chim có trứng|tổ trứng
🫎|nai sừng tấm|nai
🫏|con lừa|lừa
🪽|đôi cánh|cánh thiên thần
🐦‍⬛|chim đen|quạ
🪿|ngỗng|ngỗng
🪼|sứa|biển
🪻|hoa dạ lan|hoa tím
🐦‍🔥|phượng hoàng|lửa tái sinh
🪾|cây trụi lá|cây khô
"""

    private const val FOOD_NEW = """
🫘|hạt đậu|đậu
🫗|rót nước|đổ rót
🫙|hũ thuỷ tinh|lọ hũ
🫚|củ gừng|gừng
🫛|đậu hà lan|đậu
🍋‍🟩|chanh xanh|chanh
🍄‍🟫|nấm nâu|nấm
🫜|củ cải|củ
"""

    private const val ACTIVITY_NEW = """
🛝|cầu trượt|sân chơi
🛞|bánh xe|lốp
🛟|phao cứu sinh|phao
🪩|quả cầu disco|tiệc nhảy
🪇|maracas|nhạc
🪈|ống sáo|sáo nhạc
🪉|đàn hạc|nhạc
"""

    private const val OBJECTS_NEW = """
🪫|pin yếu|hết pin
🩼|nạng|chấn thương
🩻|phim x-quang|chụp x quang
🫧|bong bóng xà phòng|bong bóng
🪪|thẻ căn cước|cccd chứng minh
🪬|bàn tay hamsa|bùa
🪭|quạt xếp|quạt
🪮|lược|chải tóc
⛓️‍💥|xích đứt|tự do
🪏|cái xẻng|xẻng
🫟|vết sơn bắn|sơn
"""

    private const val SYMBOLS_NEW = """
🩷|trái tim hồng|yêu tim
🩵|trái tim xanh nhạt|yêu tim
🩶|trái tim xám|tim
🟰|dấu bằng đậm|bằng
🛜|wifi không dây|mạng
"""

    fun find(ch: String): Emoji? = all.firstOrNull { it.ch == ch }

    fun search(query: String, limit: Int = 30): List<Emoji> {
        val q = VietChars.toAscii(query.trim())
        if (q.isEmpty()) return emptyList()
        val words = q.split(' ').filter { it.isNotEmpty() }
        return all.filter { e -> words.all { w -> e.search.contains(w) } }
            .sortedBy { if (VietChars.toAscii(it.name).startsWith(q)) 0 else 1 }
            .take(limit)
    }

    private const val SMILEYS = """
😀|mặt cười|vui cười toe toét
😃|cười mở to mắt|vui
😄|cười híp mắt|vui
😁|cười nhe răng|vui
😆|cười tít mắt|cười lớn haha
😅|cười toát mồ hôi|ngại
🤣|cười lăn lộn|cười haha
😂|cười chảy nước mắt|cười haha
🙂|mỉm cười|cười nhẹ
🙃|mặt lộn ngược|đùa
😉|nháy mắt|đùa
😊|cười ngượng|vui dễ thương
😇|thiên thần|ngoan
🥰|mặt cười với trái tim|yêu thương
😍|mắt trái tim|yêu thích
🤩|mắt ngôi sao|thích phấn khích
😘|hôn gió|hôn yêu
😗|hôn|hôn
😚|hôn nhắm mắt|hôn
😋|ngon miệng|ăn ngon
😛|lè lưỡi|đùa
😜|lè lưỡi nháy mắt|đùa
🤪|mặt điên|đùa
😝|lè lưỡi nhắm mắt|đùa
🤑|mặt tiền|tiền giàu
🤗|ôm|ôm vui
🤭|che miệng cười|ngại
🤫|suỵt|im lặng bí mật
🤔|suy nghĩ|nghĩ
🤐|kéo khoá miệng|im lặng
🤨|nhướng mày|nghi ngờ
😐|mặt vô cảm|bình thường
😑|mặt không biểu cảm|chán
😶|không miệng|im lặng
😏|cười khẩy|đểu
😒|không vui|chán
🙄|đảo mắt|chán
😬|nhăn răng|ngại
😮‍💨|thở ra|mệt
🤥|nói dối|mũi dài
😌|nhẹ nhõm|bình yên
😔|buồn suy tư|buồn
😪|buồn ngủ|ngủ
🤤|chảy nước miếng|thèm
😴|ngủ|ngủ zzz
😷|đeo khẩu trang|ốm bệnh
🤒|sốt|ốm bệnh
🤕|băng đầu|đau
🤢|buồn nôn|ốm
🤮|nôn|ốm
🤧|hắt hơi|cảm
🥵|nóng|nóng bức
🥶|lạnh|lạnh cóng
🥴|chóng mặt|say
😵|choáng|chóng mặt
🤯|nổ não|sốc
🤠|cao bồi|mũ
🥳|tiệc tùng|chúc mừng sinh nhật
😎|đeo kính râm|ngầu
🤓|mọt sách|học
🧐|soi kính|xem xét
😕|bối rối|khó hiểu
😟|lo lắng|lo
🙁|hơi buồn|buồn
😮|há miệng|ngạc nhiên
😯|ngạc nhiên|bất ngờ
😲|kinh ngạc|sốc
😳|đỏ mặt|ngại xấu hổ
🥺|mắt cún con|năn nỉ xin
😦|nhíu mày há miệng|lo
😧|đau khổ|lo
😨|sợ hãi|sợ
😰|lo âu toát mồ hôi|sợ
😥|thất vọng nhẹ nhõm|buồn
😢|khóc|buồn
😭|khóc to|buồn khóc
😱|hét lên vì sợ|sợ sốc
😖|bối rối khổ sở|khó chịu
😣|cố chịu|khó chịu
😞|thất vọng|buồn
😓|toát mồ hôi|mệt
😩|mệt mỏi|chán
😫|kiệt sức|mệt
🥱|ngáp|buồn ngủ
😤|hậm hực|tức
😡|giận đỏ mặt|tức giận
😠|giận|tức
🤬|chửi thề|tức giận
😈|quỷ cười|nghịch
👿|quỷ giận|tức
💀|đầu lâu|chết
💩|cục phân|đùa
🤡|chú hề|hề
👻|con ma|ma
👽|người ngoài hành tinh|ufo
🤖|người máy|robot
😺|mèo cười|mèo
😹|mèo cười ra nước mắt|mèo
😻|mèo mắt trái tim|mèo yêu
🙈|khỉ che mắt|không thấy ngại
🙉|khỉ che tai|không nghe
🙊|khỉ che miệng|không nói
"""

    private const val PEOPLE = """
👋|vẫy tay|chào xin chào
🤚|giơ mu bàn tay|tay
✋|giơ tay|dừng
🖐️|xoè tay|tay
👌|ok|được đồng ý
🤌|chụm ngón tay|ý
🤏|một chút xíu|nhỏ
✌️|chữ v|chiến thắng hoà bình
🤞|bắt chéo ngón tay|may mắn
🤟|yêu bạn|yêu
🤘|dấu sừng|rock
🤙|gọi cho tôi|gọi điện
👈|chỉ trái|trái
👉|chỉ phải|phải
👆|chỉ lên|trên
👇|chỉ xuống|dưới
☝️|ngón trỏ|một
👍|like|thích đồng ý tốt
👎|dislike|không thích
✊|nắm tay|đấm
👊|đấm|đấm
👏|vỗ tay|hoan hô khen
🙌|giơ hai tay|hoan hô
🫶|tay trái tim|yêu thương
👐|mở hai tay|ôm
🤲|chắp tay xin|cầu nguyện
🤝|bắt tay|hợp tác thoả thuận
🙏|chắp tay|cảm ơn cầu nguyện xin
💪|cơ bắp|khoẻ mạnh
👀|đôi mắt|nhìn xem
👂|tai|nghe
👃|mũi|ngửi
👄|miệng|môi
🧠|bộ não|thông minh
👶|em bé|trẻ con
🧒|trẻ em|con
👦|bé trai|con trai
👧|bé gái|con gái
👨|đàn ông|nam
👩|phụ nữ|nữ
👴|ông|ông già
👵|bà|bà già
👮|cảnh sát|công an
👷|công nhân|xây dựng
💂|lính gác|bảo vệ
🧑‍⚕️|nhân viên y tế|bác sĩ
🧑‍🎓|sinh viên|tốt nghiệp học
🧑‍🏫|giáo viên|thầy cô
🧑‍💻|lập trình viên|máy tính
🧑‍🍳|đầu bếp|nấu ăn
🤰|bà bầu|mang thai
🙋|giơ tay hỏi|xin chào
🙆|ok bằng tay|được
🙅|không bằng tay|không cấm
🤷|nhún vai|không biết
🤦|che mặt|chán facepalm
🙇|cúi chào|xin lỗi
💁|nhân viên hướng dẫn|thông tin
🚶|đi bộ|đi
🏃|chạy|chạy bộ
💃|nhảy|múa
🕺|nhảy nam|múa
👫|cặp đôi|đôi
💑|cặp đôi trái tim|yêu
👪|gia đình|nhà
"""

    private const val NATURE = """
🐶|chó|cún
🐱|mèo|meo
🐭|chuột|chuột
🐹|chuột hamster|chuột
🐰|thỏ|thỏ
🦊|cáo|cáo
🐻|gấu|gấu
🐼|gấu trúc|gấu
🐨|gấu koala|gấu
🐯|hổ|cọp
🦁|sư tử|sư tử
🐮|bò|bò
🐷|lợn|heo
🐸|ếch|ếch
🐵|khỉ|khỉ
🐔|gà|gà
🐧|chim cánh cụt|chim
🐦|chim|chim
🐤|gà con|gà
🦆|vịt|vịt
🦅|đại bàng|chim
🦉|cú|chim
🐴|ngựa|ngựa
🦄|kỳ lân|ngựa
🐝|ong|ong
🦋|bướm|bướm
🐌|ốc sên|ốc
🐞|bọ rùa|bọ
🐢|rùa|rùa
🐍|rắn|rắn
🐙|bạch tuộc|mực
🦀|cua|cua
🦐|tôm|tôm
🐟|cá|cá
🐬|cá heo|cá
🐳|cá voi|cá
🐊|cá sấu|sấu
🐘|voi|voi
🐃|trâu|trâu
🐐|dê|dê
🐑|cừu|cừu
🐕|con chó|chó
🐈|con mèo|mèo
🐓|gà trống|gà
🌵|xương rồng|cây
🎄|cây thông noel|giáng sinh
🌲|cây thông|cây
🌳|cây xanh|cây
🌴|cây dừa|cây
🌱|mầm cây|cây
🍀|cỏ bốn lá|may mắn
🍁|lá phong|lá
🍂|lá rụng|mùa thu
🌷|hoa tulip|hoa
🌹|hoa hồng|hoa yêu
🌺|hoa dâm bụt|hoa
🌸|hoa anh đào|hoa đào
🌼|hoa cúc|hoa
🌻|hoa hướng dương|hoa
💐|bó hoa|hoa tặng
🌞|mặt trời cười|nắng
☀️|mặt trời|nắng
🌙|trăng khuyết|trăng đêm
⭐|ngôi sao|sao
🌟|sao lấp lánh|sao
✨|lấp lánh|sao
⚡|tia sét|điện
🔥|lửa|cháy hot
🌈|cầu vồng|màu
☁️|mây|mây
🌧️|mưa|mưa
⛈️|giông bão|mưa sấm
❄️|bông tuyết|lạnh
☃️|người tuyết|tuyết
🌊|sóng biển|biển
💧|giọt nước|nước
"""

    private const val FOOD = """
🍎|táo đỏ|táo
🍏|táo xanh|táo
🍊|cam|cam
🍋|chanh|chanh
🍌|chuối|chuối
🍉|dưa hấu|dưa
🍇|nho|nho
🍓|dâu tây|dâu
🍒|anh đào|cherry
🍑|đào|đào
🥭|xoài|xoài
🍍|dứa|thơm
🥥|dừa|dừa
🥝|kiwi|kiwi
🍅|cà chua|cà chua
🍆|cà tím|cà
🥑|bơ|bơ
🥦|súp lơ xanh|rau
🥬|rau cải|rau
🥒|dưa chuột|dưa leo
🌶️|ớt|cay
🌽|ngô|bắp
🥕|cà rốt|cà rốt
🧄|tỏi|tỏi
🧅|hành tây|hành
🥔|khoai tây|khoai
🍠|khoai lang|khoai
🍞|bánh mì|bánh
🥖|bánh mì que|bánh mì
🥐|bánh sừng bò|bánh
🧀|phô mai|phô mai
🥚|trứng|trứng
🍳|trứng ốp la|trứng chiên
🥓|thịt xông khói|thịt
🍗|đùi gà|gà rán
🍖|thịt có xương|thịt
🍔|bánh hamburger|bánh
🍟|khoai tây chiên|khoai
🍕|pizza|bánh
🌭|xúc xích|hotdog
🥪|bánh mì kẹp|bánh mì
🍜|tô mì|phở bún mì
🍲|nồi lẩu|lẩu canh
🍛|cơm cà ri|cơm
🍚|cơm|cơm
🍙|cơm nắm|cơm
🍣|sushi|cá
🍤|tôm chiên|tôm
🥟|bánh bao|há cảo
🍦|kem ốc quế|kem
🍨|kem|kem
🍰|bánh ngọt|bánh
🎂|bánh sinh nhật|sinh nhật
🧁|bánh cupcake|bánh
🍩|bánh donut|bánh
🍪|bánh quy|bánh
🍫|sô cô la|kẹo
🍬|kẹo|kẹo
🍭|kẹo mút|kẹo
☕|cà phê|cafe
🍵|trà|chè trà
🧋|trà sữa|trà sữa
🥤|cốc nước ngọt|nước
🍺|cốc bia|bia
🍻|cụng ly bia|bia nhậu dô
🥂|cụng ly|chúc mừng
🍷|rượu vang|rượu
🥃|ly rượu|rượu
🍾|chai sâm panh|chúc mừng
🥢|đũa|đũa
🍴|dao dĩa|ăn
"""

    private const val ACTIVITY = """
⚽|bóng đá|bóng
🏀|bóng rổ|bóng
🏐|bóng chuyền|bóng
🏸|cầu lông|cầu
🏓|bóng bàn|bóng
🎾|quần vợt|tennis
⛳|golf|golf
🏊|bơi|bơi lội
🚴|đạp xe|xe đạp
🏋️|tập tạ|gym
🧘|yoga|thiền
🏆|cúp|vô địch
🥇|huy chương vàng|nhất
🎮|chơi game|game
🎲|xúc xắc|game
🎯|trúng đích|mục tiêu
🎤|micro|hát karaoke
🎧|tai nghe|nhạc
🎸|đàn ghi ta|nhạc
🎹|đàn piano|nhạc
🎬|quay phim|phim
🎨|vẽ tranh|màu
🎉|pháo giấy|chúc mừng tiệc
🎊|bóng giấy|chúc mừng
🎁|quà|quà tặng
🎈|bóng bay|sinh nhật
🎆|pháo hoa|tết
🧧|bao lì xì|tết lì xì
🏮|đèn lồng|tết trung thu
🚗|ô tô|xe hơi
🚕|taxi|xe
🚌|xe buýt|xe
🚑|xe cứu thương|xe
🚓|xe cảnh sát|xe
🏍️|xe máy|xe
🛵|xe tay ga|xe máy
🚲|xe đạp|xe
✈️|máy bay|bay du lịch
🚀|tên lửa|nhanh
🚢|tàu thuỷ|tàu
🚆|tàu hoả|tàu
⛽|cây xăng|xăng
🏠|ngôi nhà|nhà
🏢|toà nhà|văn phòng
🏥|bệnh viện|viện
🏫|trường học|trường
⛪|nhà thờ|nhà thờ
🏖️|bãi biển|biển du lịch
⛰️|núi|núi
🏕️|cắm trại|trại
🗺️|bản đồ|đường
"""

    private const val OBJECTS = """
📱|điện thoại|di động
💻|máy tính xách tay|laptop
⌨️|bàn phím|gõ
🖥️|máy tính bàn|máy tính
📷|máy ảnh|chụp ảnh
📺|ti vi|tv
⏰|đồng hồ báo thức|giờ
⌛|đồng hồ cát|thời gian
💡|bóng đèn|ý tưởng
🔦|đèn pin|đèn
💰|túi tiền|tiền
💵|tiền đô|tiền
💳|thẻ ngân hàng|thẻ
💎|kim cương|đá quý
🔧|cờ lê|sửa
🔨|búa|sửa
🔑|chìa khoá|khoá
🔒|ổ khoá|khoá bảo mật
🚪|cửa|cửa
🛏️|giường|ngủ
🛒|xe đẩy hàng|mua sắm
🎒|ba lô|cặp
👓|kính|kính
👕|áo phông|áo
👖|quần bò|quần
👗|váy|đầm
👟|giày thể thao|giày
👠|giày cao gót|giày
👜|túi xách|túi
🧢|mũ lưỡi trai|mũ
💄|son môi|son
💍|nhẫn|cưới
✏️|bút chì|viết
🖊️|bút|viết
📝|ghi chép|ghi chú
📚|sách|học
📖|sách mở|đọc
📅|lịch|ngày
📌|ghim|ghim
📎|kẹp giấy|kẹp
✂️|kéo|cắt
📦|hộp|gói hàng
✉️|phong bì|thư
📧|email|thư
📞|điện thoại bàn|gọi
🔔|chuông|thông báo
💊|thuốc|ốm
💉|tiêm|vắc xin
🧸|gấu bông|đồ chơi
"""

    private const val SYMBOLS = """
❤️|trái tim đỏ|yêu tim
🧡|trái tim cam|tim
💛|trái tim vàng|tim
💚|trái tim xanh lá|tim
💙|trái tim xanh dương|tim
💜|trái tim tím|tim
🖤|trái tim đen|tim
🤍|trái tim trắng|tim
💔|trái tim vỡ|buồn chia tay
❣️|chấm than trái tim|tim
💕|hai trái tim|yêu tim
💞|trái tim xoay|yêu tim
💓|trái tim đập|yêu tim
💗|trái tim lớn dần|yêu tim
💖|trái tim lấp lánh|yêu tim
💘|trái tim mũi tên|yêu tim
💯|một trăm điểm|tuyệt
✅|dấu tích xanh|đúng xong
✔️|dấu tích|đúng
❌|dấu x|sai không
❗|chấm than|chú ý
❓|chấm hỏi|hỏi
⚠️|cảnh báo|chú ý
🚫|cấm|không
⛔|cấm vào|không
♻️|tái chế|tái chế
🆗|ok|được
🆕|mới|mới
🆘|cứu|sos
💤|ngủ zzz|ngủ
💬|bong bóng thoại|nói chat
💭|suy nghĩ|nghĩ
🔴|chấm đỏ|đỏ
🟢|chấm xanh|xanh
🔵|chấm xanh dương|xanh
⚪|chấm trắng|trắng
⚫|chấm đen|đen
➡️|mũi tên phải|phải
⬅️|mũi tên trái|trái
⬆️|mũi tên lên|lên
⬇️|mũi tên xuống|xuống
🔄|vòng lặp|làm mới
➕|dấu cộng|cộng
➖|dấu trừ|trừ
✖️|dấu nhân|nhân
➗|dấu chia|chia
🇻🇳|cờ việt nam|việt nam vn
"""
}
