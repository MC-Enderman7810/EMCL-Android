package net.kdt.pojavlaunch.emcl

import android.content.Context
import android.icu.util.ChineseCalendar
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Calendar

/**
 * 节日识别全部使用手机本地时区/本地日期，不使用服务器时间。
 * 农历节日使用 Android 自带的 ChineseCalendar（minSdk 26 可用）。
 */
object HolidayDetector {
    data class Holiday(
        val id: String,
        val name: String,
        val greeting: String,
        val note: String,
        val icon: String,
        val dateLabel: String,
        val memorial: Boolean = false
    )

    data class Preset(val id: String, val label: String, val imageRes: Int)

    private val isoDate: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE

    private data class Lunar(val month: Int, val day: Int, val leap: Boolean)

    private fun lunarOf(date: LocalDate): Lunar? {
        return try {
            val cal = ChineseCalendar()
            cal.timeInMillis = date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val month = cal.get(Calendar.MONTH) + 1
            val day = cal.get(Calendar.DAY_OF_MONTH)
            val leap = cal.get(ChineseCalendar.IS_LEAP_MONTH) == 1
            if (month in 1..12 && day in 1..30) Lunar(month, day, leap) else null
        } catch (_: Throwable) {
            null
        }
    }

    private fun nextDay(date: LocalDate): LocalDate = date.plusDays(1)

    private fun isNthWeekday(date: LocalDate, month: Int, weekday: DayOfWeek, n: Int): Boolean {
        if (date.monthValue != month) return false
        val first = LocalDate.of(date.year, month, 1)
        val offset = (weekday.value - first.dayOfWeek.value + 7) % 7
        return date.dayOfMonth == 1 + offset + (n - 1) * 7
    }

    fun current(date: LocalDate = LocalDate.now()): Holiday? {
        val lunar = lunarOf(date)
        val nextLunar = lunarOf(nextDay(date))
        val label = date.format(isoDate)
        val m = date.monthValue
        val d = date.dayOfMonth

        fun fixed(id: String, name: String, greeting: String, icon: String, note: String,
                  month: Int, day: Int, memorial: Boolean = false): Holiday? =
            if (m == month && d == day) Holiday(id, name, greeting, note, icon, label, memorial) else null

        fun lunarHoliday(id: String, name: String, greeting: String, icon: String, note: String,
                         month: Int, day: Int): Holiday? =
            if (lunar != null && !lunar.leap && lunar.month == month && lunar.day == day)
                Holiday(id, name, greeting, note, icon, label) else null

        // 元旦 / 跨年夜 / 情人节 / 妇女节 / 愚人节 / 劳动节
        fixed("newyear", "元旦", "新年快乐", "新", "新的一年，愿你继续向前。", 1, 1)?.let { return it }
        fixed("valentine", "情人节", "情人节快乐", "心", "愿你被温柔以待。", 2, 14)?.let { return it }
        fixed("women", "妇女节", "节日快乐", "她", "致敬每一位了不起的她。", 3, 8)?.let { return it }
        fixed("aprilfools", "愚人节", "愚人节快乐", "趣", "轻松一下，别当真。", 4, 1)?.let { return it }
        fixed("labor", "劳动节", "劳动节快乐", "劳", "向每一位劳动者致敬。", 5, 1)?.let { return it }

        // 除夕：第二天是农历正月初一。ChineseCalendar 能可靠给出农历月日。
        if (nextLunar != null && !nextLunar.leap && nextLunar.month == 1 && nextLunar.day == 1) {
            return Holiday("springeve", "除夕", "除夕快乐", "夕", "辞旧迎新，阖家团圆。", label)
        }
        lunarHoliday("spring", "春节", "春节快乐", "春", "新春安康，万事顺意。", 1, 1)?.let { return it }
        lunarHoliday("lantern", "元宵节", "元宵节快乐", "灯", "月圆人圆，灯火可亲。", 1, 15)?.let { return it }

        // 清明是节气，日期每年在 4 月 4/5 日浮动；这里按两天识别，页面注明以日历为准。
        if (m == 4 && (d == 4 || d == 5)) {
            return Holiday("qingming", "清明节", "清明安康", "清", "慎终追远，珍惜当下。", label)
        }

        if (isNthWeekday(date, 5, DayOfWeek.SUNDAY, 2)) {
            return Holiday("mother", "母亲节", "母亲节快乐", "爱", "记得对妈妈说一声谢谢。", label)
        }
        fixed("children", "儿童节", "儿童节快乐", "童", "愿你永远保有好奇心。", 6, 1)?.let { return it }
        if (isNthWeekday(date, 6, DayOfWeek.SUNDAY, 3)) {
            return Holiday("father", "父亲节", "父亲节快乐", "父", "记得陪爸爸说说话。", label)
        }

        // 中考/高考全国各省时间不完全一致：采用常见日期，详情页提示以当地考试院为准。
        if (m == 6 && d in 15..17) {
            return Holiday("zhongkao", "中考", "中考加油", "中", "沉着应考，落笔生花。", label)
        }
        if (m == 6 && d in 7..8) {
            return Holiday("gaokao", "高考", "高考加油", "高", "愿你合上笔盖时，有战士收刀入鞘的骄傲。", label)
        }

        lunarHoliday("dragonboat", "端午节", "端午安康", "粽", "粽叶飘香，平安顺遂。", 5, 5)?.let { return it }
        fixed("teachers", "教师节", "教师节快乐", "师", "感谢每一位引路人。", 9, 10)?.let { return it }
        fixed("victory", "中国人民抗日战争胜利纪念日", "铭记历史 · 珍爱和平", "和",
            "1945 年 9 月 3 日，中国人民抗日战争胜利。", 9, 3)?.let { return it }
        lunarHoliday("midautumn", "中秋节", "中秋快乐", "月", "但愿人长久，千里共婵娟。", 8, 15)?.let { return it }
        fixed("national", "国庆节", "国庆节快乐", "国", "愿山河锦绣，国泰民安。", 10, 1)?.let { return it }
        lunarHoliday("double9", "重阳节", "重阳安康", "菊", "敬老爱老，岁岁安康。", 9, 9)?.let { return it }
        fixed("halloween", "万圣节", "万圣节快乐", "南", "今晚适合一点点冒险。", 10, 31)?.let { return it }
        if (isNthWeekday(date, 11, DayOfWeek.THURSDAY, 4)) {
            return Holiday("thanksgiving", "感恩节", "感恩节快乐", "恩", "谢谢一路同行的你。", label)
        }
        fixed("memorial", "南京大屠杀死难者国家公祭日", "铭记历史 · 珍爱和平", "念",
            "缅怀遇难同胞，珍爱和平。", 12, 13, memorial = true)?.let { return it }
        fixed("christmas", "圣诞节", "圣诞快乐", "诞", "愿平安与温暖常在。", 12, 25)?.let { return it }
        if (m == 7 && d == 1) {
            return Holiday("hkmo", "港澳回归日", "庆祝回归", "归",
                "1997 年 7 月 1 日香港回归祖国。", label)
        }
        if (m == 12 && d == 20) {
            return Holiday("hkmo", "港澳回归日", "庆祝回归", "归",
                "1999 年 12 月 20 日澳门回归祖国。", label)
        }
        if (m == 12 && d == 31) {
            return Holiday("newyearseve", "跨年夜", "新年快乐", "跨", "和这一年好好告别。", label)
        }

        // 小年：北方腊月二十三、南方腊月二十四。
        if (lunar != null && !lunar.leap && lunar.month == 12 && lunar.day == 23) {
            return Holiday("xiaonian-n", "小年（北方）", "小年快乐", "年", "小年到，年味浓。", label)
        }
        if (lunar != null && !lunar.leap && lunar.month == 12 && lunar.day == 24) {
            return Holiday("xiaonian-s", "小年（南方）", "小年快乐", "年", "小年到，年味浓。", label)
        }
        return null
    }

    fun imageFor(id: String?): Int? = when (id) {
        "newyear", "newyearseve" -> net.kdt.pojavlaunch.R.drawable.holiday_newyear
        "spring", "springeve", "xiaonian-n", "xiaonian-s" -> net.kdt.pojavlaunch.R.drawable.holiday_spring
        "lantern" -> net.kdt.pojavlaunch.R.drawable.holiday_lantern
        "midautumn" -> net.kdt.pojavlaunch.R.drawable.holiday_midautumn
        "christmas" -> net.kdt.pojavlaunch.R.drawable.holiday_christmas
        "national", "hkmo", "victory" -> net.kdt.pojavlaunch.R.drawable.holiday_national
        "memorial" -> net.kdt.pojavlaunch.R.drawable.holiday_memorial
        else -> null
    }

    val presets: List<Preset> = listOf(
        Preset("auto", "自动跟随节日", net.kdt.pojavlaunch.R.drawable.home_panorama),
        Preset("default", "默认全景", net.kdt.pojavlaunch.R.drawable.home_panorama),
        Preset("newyear", "新年 / 跨年", net.kdt.pojavlaunch.R.drawable.holiday_newyear),
        Preset("spring", "春节 / 除夕 / 小年", net.kdt.pojavlaunch.R.drawable.holiday_spring),
        Preset("lantern", "元宵 / 灯笼", net.kdt.pojavlaunch.R.drawable.holiday_lantern),
        Preset("midautumn", "中秋", net.kdt.pojavlaunch.R.drawable.holiday_midautumn),
        Preset("christmas", "圣诞", net.kdt.pojavlaunch.R.drawable.holiday_christmas),
        Preset("national", "国庆 / 回归 / 抗战", net.kdt.pojavlaunch.R.drawable.holiday_national),
        Preset("memorial", "国家公祭日", net.kdt.pojavlaunch.R.drawable.holiday_memorial)
    )
}

/** 只保存在本机 SharedPreferences，不上传网络。 */
object HolidayPreferences {
    private const val FILE = "emcl_holiday"
    private const val KEY = "home_image_preset"
    private const val KEY_CUSTOM = "custom_home_image"

    fun get(context: Context): String =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, "auto") ?: "auto"

    fun set(context: Context, preset: String) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(KEY, preset).apply()
    }

    fun customPath(context: Context): String? =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY_CUSTOM, null)

    fun setCustomPath(context: Context, path: String?) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(KEY_CUSTOM, path).apply()
    }
}
