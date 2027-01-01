package br.com.lume

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/** The lights that move behind a date. */
enum class Lights { BOKEH, STARS, EMBERS, FIREWORKS, HEARTS, BUBBLES, CALM }

/**
 * What a date puts on the home screen. [tint] is for the greeting and the glow of the ornament, [left] and [right] for the
 * light on each side of the background, and [colors] for the [lights] that move over it.
 */
enum class Festa(val tint: Int, val left: Int, val right: Int, val lights: Lights, vararg val colors: Int) {
    NATAL(0xFFD166, 0x1E8A5A, 0xB5303F, Lights.BOKEH, 0xFF6B6B, 0xFFD27A, 0x6FE0A0, 0xFFB26B),
    ANO_NOVO(0xFFE08A, 0x4A3FA8, 0xA8742A, Lights.FIREWORKS, 0xFFD27A, 0x9DB8FF, 0xFFA6CE),
    REIS(0xFFD166, 0x2D4AA0, 0x9A6A24, Lights.STARS, 0xFFE9B0, 0xFFFFFF),
    CARNAVAL(0xFFD54F, 0x8A2FA8, 0x127F92, Lights.BOKEH, 0xFF6FB5, 0xFFD27A, 0x5FD0F0, 0x9BE07A, 0xC08BFF),
    PASCOA(0xF8BBD0, 0x9A4F86, 0x2F8A78, Lights.BOKEH, 0xFFB3D1, 0xFFF0A8, 0xA8F0D0, 0xB9D4FF),
    SANTA(0xF3DCC0, 0x55407E, 0x6E4A36, Lights.CALM, 0xF3DCC0, 0xCDB8F0),
    JUNINA(0xFFCC80, 0xB5541C, 0x2C4AA0, Lights.EMBERS, 0xFFB35C, 0xFFD98A, 0xFF8A4C),
    FLORES(0xF8BBD0, 0xA83F78, 0x2F7D58, Lights.BOKEH, 0xFFA6CB, 0xFFD9E8, 0xFFDB9A, 0xA6E6B4),
    NAMORADOS(0xFF9FB0, 0xB52A55, 0x7A2A7A, Lights.HEARTS, 0xFF7A93, 0xFFB3C0, 0xFF5C86),
    PAIS(0x9CCBFA, 0x2A5FA8, 0x8A6A2A, Lights.BOKEH, 0x8CC8FF, 0xFFE0A0, 0xC7E4FF),
    CRIANCAS(0xFFE082, 0x2476B8, 0xB5527E, Lights.BOKEH, 0xFF8A80, 0xFFD27A, 0x7BE0A4, 0x7CC4FF, 0xE59BFF),
    HALLOWEEN(0xFFAB40, 0xB5561A, 0x5E2F9A, Lights.EMBERS, 0xFFA14A, 0xFFC27A, 0xB78BFF),
    MUERTOS(0xFFB74D, 0xB5561F, 0x9A2A6E, Lights.BOKEH, 0xFFA84A, 0xFF7FB0, 0xFFD27A, 0xB88BFF),
    LUNAR(0xFFD54F, 0xB02A2A, 0x94501C, Lights.EMBERS, 0xFFC857, 0xFF7A5C, 0xFFE3A0),
    LUA(0xFFE9A8, 0x344C9E, 0x7A6230, Lights.STARS, 0xFFF3CC, 0xC9D8FF),
    PATRICK(0xA5E0A8, 0x1F8A4C, 0x5E7D24, Lights.BOKEH, 0x7FE09A, 0xC6F08A, 0xFFE08A),
    DIWALI(0xFFC860, 0xB5661A, 0x7A2A86, Lights.BOKEH, 0xFFC14D, 0xFFE29A, 0xFF9A4D, 0xF08AD0),
    HOLI(0xF8A5D8, 0xB52A8A, 0x1A86A8, Lights.BOKEH, 0xFF6FC0, 0xFFD24D, 0x5CD6F5, 0x9CE85A, 0xC58BFF),
    EID(0xFFE08A, 0x147A78, 0x6E5A2A, Lights.STARS, 0xFFE9B0, 0xB8F5EA),
    HANUKA(0x9CC9FF, 0x2A56B5, 0x4A5A9A, Lights.BOKEH, 0x8CC0FF, 0xFFFFFF, 0xFFE2A0),
    GRACAS(0xFFB74D, 0xA8501A, 0x7E3A1E, Lights.BOKEH, 0xFFA94D, 0xFFD28A, 0xE8743A),
    TRABALHO(0xFFCC80, 0x9A6220, 0x4E5A6E, Lights.CALM, 0xFFCC80, 0xC9D6E6),
    TERRA(0xA5E0A8, 0x2370A8, 0x2F8A4C, Lights.BOKEH, 0x8CC8FF, 0x8FE0A0, 0xD8F5B0),
    PATRIA(0xFFF3C4, 0x3A4A9A, 0x7A5A2A, Lights.FIREWORKS),
    CONSCIENCIA(0xFFD54F, 0xA83A1E, 0x2F7D3E, Lights.BOKEH, 0xF0564A, 0xFFC93C, 0x62C06E, 0xF59A4A),
    PAPOULAS(0xF5A3A3, 0x8E2A34, 0x3A4A5E, Lights.CALM, 0xF08A8A, 0xD8DEE8),
    AGUA(0x81D4FA, 0x1478B0, 0x1A8A92, Lights.BUBBLES, 0x8ADCFF, 0xC9F3FF, 0x9AF0E0),
    TANABATA(0xB3E5FC, 0x3A4AB0, 0x6E3A9A, Lights.STARS, 0xD6ECFF, 0xFFD6F0),
    VERAO(0xFFF59D, 0xA88A1E, 0x2F8A4C, Lights.BOKEH, 0xFFF08A, 0xFFD27A, 0xB6F09A),
    LIVROS(0xFFE0B2, 0x8A5A2E, 0x2F4F86, Lights.STARS, 0xFFE0B2, 0xFFF6E0)
}

/** A date being celebrated. [places] are the ISO codes of the countries that keep it: empty for all of them, and with "!" before the ones that do not. */
data class Holiday(val name: String, val greeting: String, val theme: Festa, val places: String, val from: LocalDate, val to: LocalDate) {
    /** Whose flag it is. */
    val country get() = places.takeIf { it.length == 2 }.orEmpty()
    /** Seasons, such as December before Christmas, give way to any date of its own. */
    val season get() = from.plusDays(9).isBefore(to)
    fun keptIn(code: String) = if (places.startsWith('!')) code !in places else places.isEmpty() || code in places
}

/** The country of the device, from the time zone set on it, which is right even when Android itself is in another language. */
fun deviceCountry(zone: String = java.util.TimeZone.getDefault().id): String =
    (runCatching { android.icu.util.TimeZone.getRegion(zone) }.getOrNull()?.takeIf { it in countries } ?: java.util.Locale.getDefault().country.takeIf { it in countries } ?: "BR")

/** The country whose dates count: the one of the device, or the one that the person chose. */
fun festiveCountry(chosen: String?) = chosen?.takeIf { it in countries } ?: deviceCountry()

internal val countries = """AO Angola,AE Emirados Árabes,AM Armênia,AR Argentina,AT Áustria,AU Austrália,AZ Azerbaijão,BB Barbados,BD Bangladesh,BE Bélgica,
BG Bulgária,BH Bahrein,BO Bolívia,BR Brasil,BS Bahamas,CA Canadá,CH Suíça,CI Costa do Marfim,CL Chile,CM Camarões,CN China,CO Colômbia,CR Costa Rica,
CU Cuba,CV Cabo Verde,CZ Tchéquia,DE Alemanha,DK Dinamarca,DO Rep. Dominicana,DZ Argélia,EC Equador,EE Estônia,EG Egito,ES Espanha,ET Etiópia,FI Finlândia,
FJ Fiji,FR França,GB Reino Unido,GE Geórgia,GH Gana,GR Grécia,GT Guatemala,GW Guiné-Bissau,GY Guiana,HN Honduras,HR Croácia,HU Hungria,ID Indonésia,IE Irlanda,
IL Israel,IN Índia,IQ Iraque,IS Islândia,IT Itália,JM Jamaica,JO Jordânia,JP Japão,KE Quênia,KR Coreia do Sul,KW Kuwait,KZ Cazaquistão,LB Líbano,LK Sri Lanka,LT Lituânia,
LU Luxemburgo,LV Letônia,MA Marrocos,MN Mongólia,MX México,MY Malásia,MZ Moçambique,NA Namíbia,NG Nigéria,NI Nicarágua,NL Holanda,NO Noruega,NP Nepal,
NZ Nova Zelândia,PA Panamá,PE Peru,PG Papua-Nova Guiné,PH Filipinas,PK Paquistão,PL Polônia,PT Portugal,PY Paraguai,QA Catar,RO Romênia,RS Sérvia,RU Rússia,
SA Arábia Saudita,SE Suécia,SG Singapura,SK Eslováquia,SN Senegal,SR Suriname,ST São Tomé e Príncipe,SV El Salvador,TH Tailândia,TL Timor-Leste,TN Tunísia,
TR Turquia,TT Trinidad e Tobago,TZ Tanzânia,UA Ucrânia,US Estados Unidos,UY Uruguai,UZ Uzbequistão,VE Venezuela,VN Vietnã,ZA África do Sul,ZW Zimbábue"""
    .replace("\n", "").split(',').associate { it.take(2) to it.drop(3) }

/** The national days, month-day and country. All with the flag, and fireworks in the sky. */
private const val NATIONAL = """01-26 AU,01-26 IN,02-04 LK,02-06 NZ,02-11 JP,02-15 RS,02-16 LT,02-23 GY,02-24 EE,02-25 KW,02-27 DO,03-03 BG,03-06 GH,03-20 TN,03-21 NA,
03-23 PK,03-25 GR,03-26 BD,04-04 SN,04-18 ZW,04-25 PT,04-27 ZA,05-03 PL,05-15 PY,05-17 NO,05-20 CM,05-20 TL,05-25 AR,05-25 JO,05-26 GE,05-28 AZ,05-30 HR,
06-02 IT,06-05 DK,06-06 SE,06-10 PT,06-12 PH,06-12 RU,06-17 IS,06-23 LU,06-25 MZ,07-01 CA,07-04 US,07-05 VE,07-05 CV,07-05 DZ,07-09 AR,07-10 BS,07-11 MN,07-12 ST,
07-14 FR,07-20 CO,07-21 BE,07-23 EG,07-28 PE,08-01 CH,08-06 BO,08-06 JM,08-07 CI,08-09 SG,08-10 EC,08-14 PK,08-15 IN,08-15 KR,08-17 ID,08-20 HU,08-24 UA,08-25 UY,
08-31 MY,08-31 TT,09-01 UZ,09-01 SK,09-02 VN,09-15 GT,09-15 SV,09-15 HN,09-15 NI,09-15 CR,09-16 MX,09-16 PG,09-18 CL,09-20 NP,09-21 AM,09-23 SA,09-24 GW,
10-01 CN,10-01 NG,10-03 DE,10-03 KR,10-03 IQ,10-10 CU,10-10 FJ,10-12 ES,10-26 AT,10-28 CZ,10-29 TR,11-03 PA,11-11 AO,11-11 PL,11-18 LV,11-18 MA,11-22 LB,
11-25 SR,11-30 BB,12-01 RO,12-02 AE,12-05 TH,12-06 FI,12-09 TZ,12-12 KE,12-16 BD,12-16 BH,12-16 KZ,12-18 QA"""

// Calendars that follow the moon, already worked out. Local sightings can move them by a day.
private fun moons(first: Int, dates: String) = dates.split(' ').withIndex().associate { (i, d) -> first + i to LocalDate.parse("${first + i}-$d") }
private val lunarNewYear = moons(2026, "02-17 02-06 01-26 02-13 02-03 01-23 02-11 01-31 02-19 02-08")
private val midAutumn = moons(2026, "09-25 09-15 10-03 09-22 09-12 10-01 09-19 09-08 09-27 09-16")
private val diwali = moons(2026, "11-08 10-29 10-17 11-05 10-26 11-14 11-02 10-22 11-10 10-30")
private val holi = moons(2026, "03-04 03-22 03-11 03-01 03-20 03-09 03-27 03-16 03-05 03-24")
private val hanukkah = moons(2026, "12-05 12-25 12-13 12-02 12-21 12-10 11-28 12-17 12-07 12-26")
private val endOfRamadan = moons(2026, "03-20 03-09 02-26 02-14 02-04 01-24 01-14 01-03 12-12 12-01")
private val feastOfSacrifice = moons(2026, "05-27 05-16 05-05 04-24 04-13 04-02 03-22 03-12 03-01 02-19")

fun easter(year: Int): LocalDate {
    val a = year % 19; val b = year / 100; val c = year % 100
    val d = (19 * a + b - b / 4 - (b - (b + 8) / 25 + 1) / 3 + 15) % 30
    val e = (32 + 2 * (b % 4) + 2 * (c / 4) - d - c % 4) % 7
    val f = d + e - 7 * ((a + 11 * d + 22 * e) / 451) + 114
    return LocalDate.of(year, f / 31, f % 31 + 1)
}
/** The Easter of the Orthodox churches, by the old calendar, thirteen days behind until 2099. */
fun orthodoxEaster(year: Int): LocalDate {
    val d = (19 * (year % 19) + 15) % 30
    val f = d + (2 * (year % 4) + 4 * (year % 7) - d + 34) % 7 + 114
    return LocalDate.of(year, f / 31, f % 31 + 1).plusDays(13)
}
private fun nth(year: Int, month: Int, n: Int, day: DayOfWeek) = LocalDate.of(year, month, 1).with(TemporalAdjusters.dayOfWeekInMonth(n, day))

// Who keeps the dates that many countries share.
private const val WESTERN = "AM AO AR AT AU BB BE BO BR BS CA CH CI CL CM CO CR CU CV CZ DE DK DO EC EE ES FI FJ FR GB GH GT GW GY HN HR HU IE IS IT JM KE LT LU LV MX MZ NA NG NI NL NO NZ PA PE PG PH PL PT PY SE SK SR ST SV TL TT TZ US UY VE ZA ZW"
private const val ORTHODOX = "BG ET GE GR RO RS RU UA"
private const val MUSLIM = "AE AZ BD BH CI CM DZ EG ET GH ID IN IQ JO KE KW LB LK MA MY NG PH PK QA SA SG SN TN TR TZ UZ"
private const val NO_CHRISTMAS = "!AE AZ BH CN DZ EG ET GE IL KW KZ MA MN NP QA RS RU SA TH TN TR UZ"

/** Every date of a year, for every country. Where two fall on the same day, the first in this list counts. */
internal fun holidays(year: Int): List<Holiday> {
    val list = mutableListOf<Holiday>()
    fun add(places: String, theme: Festa, name: String, from: LocalDate?, days: Int = 1, wish: String = name) {
        if (from != null) list += Holiday(name, wish, theme, places, from, from.plusDays(days - 1L))
    }
    fun on(month: Int, day: Int) = LocalDate.of(year, month, day)
    val easter = easter(year)
    val orthodox = orthodoxEaster(year)
    val sunday = DayOfWeek.SUNDAY

    // Only of one country, or of a few.
    add("BR", Festa.PATRIA, "Tiradentes", on(4, 21))
    add("BR", Festa.NAMORADOS, "Dia dos Namorados", on(6, 12), wish = "Feliz Dia dos Namorados!")
    add("BR PT", Festa.JUNINA, "Santo Antônio", on(6, 13), wish = "Viva Santo Antônio!")
    add("BR PT", Festa.JUNINA, "São João", on(6, 23), 2, "Viva São João!")
    add("BR PT", Festa.JUNINA, "São Pedro", on(6, 29), wish = "Viva São Pedro!")
    add("BR", Festa.PATRIA, "Independência do Brasil", on(9, 7))
    add("BR", Festa.LIVROS, "Dia do Professor", on(10, 15), wish = "Feliz Dia do Professor!")
    add("BR", Festa.PATRIA, "Proclamação da República", on(11, 15))
    add("BR", Festa.CONSCIENCIA, "Consciência Negra", on(11, 20))
    add("IN NP", Festa.HOLI, "Holi", holi[year], wish = "Holi, festa das cores")
    add("IE US", Festa.PATRICK, "Dia de São Patrício", on(3, 17))
    add("TH", Festa.AGUA, "Songkran", on(4, 13), 3, "Songkran, festa da água")
    add("AU NZ", Festa.PAPOULAS, "Anzac Day", on(4, 25))
    add("NL", Festa.PATRIA, "Dia do Rei", on(4, 27).let { if (it.dayOfWeek == sunday) it.minusDays(1) else it })
    add("FI SE", Festa.VERAO, "Midsommar", on(6, 19).with(TemporalAdjusters.nextOrSame(DayOfWeek.FRIDAY)), wish = "Midsommar, o solstício")
    add("JP", Festa.TANABATA, "Tanabata", on(7, 7), wish = "Tanabata, festa das estrelas")
    add("ET", Festa.FLORES, "Enkutatash", on(9, 11), wish = "Enkutatash, ano-novo")
    add("CN KR MY SG VN", Festa.LUA, "Festival da Lua", midAutumn[year])
    add("FJ GY IN LK MY NP SG SR TT", Festa.DIWALI, "Diwali", diwali[year], 2, "Diwali, festa das luzes")
    add("MX", Festa.MUERTOS, "Día de Muertos", on(11, 1), 2)
    add("GB", Festa.PATRIA, "Noite das Fogueiras", on(11, 5))
    add("AU BE CA GB", Festa.PAPOULAS, "Dia da Lembrança", on(11, 11))
    add("CA", Festa.GRACAS, "Ação de Graças", nth(year, 10, 2, DayOfWeek.MONDAY))
    add("US", Festa.GRACAS, "Ação de Graças", nth(year, 11, 4, DayOfWeek.THURSDAY))
    add("IL", Festa.HANUKA, "Hanukkah", hanukkah[year], 8, "Feliz Hanukkah!")
    for (row in NATIONAL.replace("\n", "").split(',')) add(row.substring(6), Festa.PATRIA, "Festa nacional", LocalDate.parse("$year-${row.take(5)}"))

    // The family, each country on its own day.
    fun mothers(places: String, day: LocalDate) = add(places, Festa.FLORES, "Dia das Mães", day, wish = "Feliz Dia das Mães!")
    mothers("AT AU BE BR CA CH CL CN CO CU CZ DE DK EC EE FI GH GR HN HR IT JM JP LV MY NL NZ PE PG PH SG SK TR TT UA US UY VE ZA ZW", nth(year, 5, 2, sunday))
    mothers("AO CV ES HU LT MZ PT RO", nth(year, 5, 1, sunday)); mothers("AR", nth(year, 10, 3, sunday)); mothers("GT MX SV", on(5, 10))
    mothers("GB IE NG", easter.minusDays(21))
    fun fathers(places: String, day: LocalDate) = add(places, Festa.PAIS, "Dia dos Pais", day, wish = "Feliz Dia dos Pais!")
    fathers("BR", nth(year, 8, 2, sunday)); fathers("AU FJ NZ PG", nth(year, 9, 1, sunday)); fathers("AO BO ES HN HR IT MZ PT", on(3, 19)); fathers("UY", nth(year, 7, 2, sunday))
    fathers("AR CA CL CN CO CZ EC FR GB GH GR HU IE IN JM JP MX MY NG NL PA PE PH PY SG SK TR TT UA US VE ZA ZW", nth(year, 6, 3, sunday))
    fun children(places: String, day: LocalDate) = add(places, Festa.CRIANCAS, "Dia das Crianças", day, wish = "Feliz Dia das Crianças!")
    children("BR", on(10, 12)); children("AO BG CN CV CZ MZ PL PT RO SK UA VN", on(6, 1)); children("MX", on(4, 30)); children("JP KR", on(5, 5))

    // Kept by many countries.
    add("AO AR BO BR CV EC PA PT TT UY VE", Festa.CARNAVAL, "Carnaval", easter.minusDays(50), 4, "Bom Carnaval!")
    add("AT BR DO ES FI GR HR IT MX PL PT SE SK UY", Festa.REIS, "Dia de Reis", on(1, 6))
    add("CN ID KR MY PH SG VN", Festa.LUNAR, "Ano-Novo Lunar", lunarNewYear[year], 3, "Feliz Ano-Novo Lunar!")
    add("AR AT AU BE BG CA CH CL CN DE DK ES FI FR GB GR HR HU IE IN IT JP KR LU MX NL NO NZ PH PL PT RO SE SG SK TH US UY VN ZA", Festa.NAMORADOS, "Dia de São Valentim", on(2, 14))
    add("AZ KZ UZ", Festa.FLORES, "Nowruz", on(3, 20), 2, "Nowruz, o ano-novo persa")
    add(MUSLIM, Festa.EID, "Eid al-Fitr", endOfRamadan[year], 2, "Eid Mubarak!")
    add("$MUSLIM KZ", Festa.EID, "Eid al-Adha", feastOfSacrifice[year], 2, "Eid Mubarak!")
    for ((places, day) in listOf(WESTERN to easter, ORTHODOX to orthodox)) {
        add(places, Festa.SANTA, "Sexta-feira Santa", day.minusDays(2))
        add(places, Festa.PASCOA, "Páscoa", day.minusDays(1), 2, "Feliz Páscoa!")
    }
    add("AT BO BR DO HR PL PT", Festa.FLORES, "Corpus Christi", easter.plusDays(60))
    add("CA US", Festa.TRABALHO, "Dia do Trabalho", nth(year, 9, 1, DayOfWeek.MONDAY)); add("GB IE", Festa.TRABALHO, "Dia do Trabalho", nth(year, 5, 1, DayOfWeek.MONDAY))
    add("!AE AU CA DK GB IE IL JP KW NL NZ QA SA US", Festa.TRABALHO, "Dia do Trabalho", on(5, 1))
    add("AU BR CA DE ES FR GB IE IT NZ PT US", Festa.HALLOWEEN, "Halloween", on(10, 30), 2, "Feliz Halloween!")
    add("BO BR EC TL UY", Festa.SANTA, "Finados", on(11, 2))
    add(NO_CHRISTMAS, Festa.NATAL, "Natal", on(12, 24), 2, "Feliz Natal!")
    add("EG ET GE RS RU", Festa.NATAL, "Natal ortodoxo", on(1, 6), 2, "Feliz Natal!")

    // Kept everywhere.
    add("", Festa.ANO_NOVO, "Ano-Novo", on(1, 1), wish = "Feliz $year!")
    add("", Festa.ANO_NOVO, "Véspera de Ano-Novo", on(12, 31), wish = "Feliz ${year + 1}!")
    add("", Festa.FLORES, "Dia da Mulher", on(3, 8), wish = "Dia Internacional da Mulher")
    add("", Festa.TERRA, "Dia da Terra", on(4, 22))
    add("", Festa.LIVROS, "Dia do Livro", on(4, 23), wish = "Dia Mundial do Livro")
    add("", Festa.TERRA, "Dia do Meio Ambiente", on(6, 5))

    add("BR", Festa.JUNINA, "Festas juninas", on(6, 1), 30, "Tempo de festa junina")
    add(NO_CHRISTMAS, Festa.NATAL, "Natal chegando", on(12, 1), 30, "Boas festas!")
    return list
}

/** What is celebrated on [date] in [country]. */
fun holidayOn(date: LocalDate, country: String = "BR"): Holiday? {
    val today = holidays(date.year).filter { !date.isBefore(it.from) && !date.isAfter(it.to) && it.keptIn(country) }
    return today.firstOrNull { !it.season } ?: today.firstOrNull()
}

/** One date for each scene, from [date] on: the ones of [country], or of the whole world without it. */
fun festiveCalendar(date: LocalDate, country: String? = null): List<Holiday> = (holidays(date.year) + holidays(date.year + 1))
    .filter { !it.season && !it.to.isBefore(date) && (country == null || it.keptIn(country)) }.sortedBy { it.from }.groupBy { it.theme }.values
    .map { same -> same.firstOrNull { country != null || it.keptIn("BR") } ?: same.first() }.sortedBy { it.from }
