package com.vuhpquang.zentask.subs

import com.vuhpquang.zentask.tasks.QuickAddParser

/** A currency to pick: "VND", "Vietnamese dong", "₫". [tone] is one of `HabitIcons.TONES`, for its tile. */
data class SubCurrency(val code: String, val name: String, val sign: String, val tone: String) {
    /** "Vietnamese dong ₫", as Settings show it. */
    val title: String get() = if (sign == code) name else "$name $sign"
}

/** What picking another currency is asked with: a title and one sentence; the buttons are Cancel and Change. */
data class CurrencyChange(/** "Change to US dollar?" */ val title: String, /** "Amounts keep their numbers. 260,000 ₫ becomes $260,000." */ val text: String)

/** Every currency there is, by name. */
internal object CurrencyNames {
    /** Shown before anything is searched: the region's own first. */
    private const val FIRST = 5

    /** What stands before an amount ("$9.99"). */
    val BEFORE = mapOf(
        "USD" to "$", "EUR" to "€", "GBP" to "£", "JPY" to "¥", "KRW" to "₩", "SGD" to "S$", "THB" to "฿", "AUD" to "A$", "CAD" to "C$", "CNY" to "CN¥", "HKD" to "HK$",
        "TWD" to "NT$", "INR" to "₹", "PHP" to "₱", "NZD" to "NZ$", "MXN" to "MX$", "BRL" to "R$", "ILS" to "₪", "TRY" to "₺", "UAH" to "₴", "NGN" to "₦", "KZT" to "₸", "LAK" to "₭", "MNT" to "₮",
    )
    /** What stands after it ("260,000 ₫"). */
    val AFTER = mapOf("VND" to "₫", "DKK" to "kr", "ISK" to "kr", "NOK" to "kr", "SEK" to "kr", "PLN" to "zł", "CZK" to "Kč", "HUF" to "Ft", "RUB" to "₽", "KHR" to "៛")

    private val TONES = mapOf(
        "VND" to "blue", "USD" to "green", "EUR" to "violet", "GBP" to "amber", "JPY" to "pink", "KRW" to "violet", "SGD" to "teal", "THB" to "gold", "AUD" to "gold", "CAD" to "pink",
        "CNY" to "amber", "HKD" to "pink", "TWD" to "teal", "DKK" to "pink", "ISK" to "teal", "NOK" to "blue", "SEK" to "gold",
    )

    private val NAMES: Map<String, String> by lazy {
        """
        AED UAE dirham;AFN Afghan afghani;ALL Albanian lek;AMD Armenian dram;ANG Netherlands Antillean guilder;AOA Angolan kwanza;ARS Argentine peso;AUD Australian dollar;AWG Aruban florin;
        AZN Azerbaijani manat;BAM Bosnian convertible mark;BBD Barbadian dollar;BDT Bangladeshi taka;BGN Bulgarian lev;BHD Bahraini dinar;BIF Burundian franc;BMD Bermudian dollar;BND Brunei dollar;
        BOB Bolivian boliviano;BRL Brazilian real;BSD Bahamian dollar;BTN Bhutanese ngultrum;BWP Botswana pula;BYN Belarusian ruble;BZD Belize dollar;CAD Canadian dollar;CDF Congolese franc;CHF Swiss franc;
        CLP Chilean peso;CNY Chinese yuan;COP Colombian peso;CRC Costa Rican colón;CUP Cuban peso;CVE Cape Verdean escudo;CZK Czech koruna;DJF Djiboutian franc;DKK Danish krone;DOP Dominican peso;
        DZD Algerian dinar;EGP Egyptian pound;ERN Eritrean nakfa;ETB Ethiopian birr;EUR Euro;FJD Fijian dollar;FKP Falkland Islands pound;GBP British pound;GEL Georgian lari;GHS Ghanaian cedi;GIP Gibraltar pound;
        GMD Gambian dalasi;GNF Guinean franc;GTQ Guatemalan quetzal;GYD Guyanese dollar;HKD Hong Kong dollar;HNL Honduran lempira;HTG Haitian gourde;HUF Hungarian forint;IDR Indonesian rupiah;ILS Israeli shekel;
        INR Indian rupee;IQD Iraqi dinar;IRR Iranian rial;ISK Icelandic króna;JMD Jamaican dollar;JOD Jordanian dinar;JPY Japanese yen;KES Kenyan shilling;KGS Kyrgyzstani som;KHR Cambodian riel;KMF Comorian franc;
        KPW North Korean won;KRW South Korean won;KWD Kuwaiti dinar;KYD Cayman Islands dollar;KZT Kazakhstani tenge;LAK Lao kip;LBP Lebanese pound;LKR Sri Lankan rupee;LRD Liberian dollar;LSL Lesotho loti;
        LYD Libyan dinar;MAD Moroccan dirham;MDL Moldovan leu;MGA Malagasy ariary;MKD Macedonian denar;MMK Myanmar kyat;MNT Mongolian tögrög;MOP Macanese pataca;MRU Mauritanian ouguiya;MUR Mauritian rupee;
        MVR Maldivian rufiyaa;MWK Malawian kwacha;MXN Mexican peso;MYR Malaysian ringgit;MZN Mozambican metical;NAD Namibian dollar;NGN Nigerian naira;NIO Nicaraguan córdoba;NOK Norwegian krone;NPR Nepalese rupee;
        NZD New Zealand dollar;OMR Omani rial;PAB Panamanian balboa;PEN Peruvian sol;PGK Papua New Guinean kina;PHP Philippine peso;PKR Pakistani rupee;PLN Polish złoty;PYG Paraguayan guaraní;QAR Qatari riyal;
        RON Romanian leu;RSD Serbian dinar;RUB Russian ruble;RWF Rwandan franc;SAR Saudi riyal;SBD Solomon Islands dollar;SCR Seychellois rupee;SDG Sudanese pound;SEK Swedish krona;SGD Singapore dollar;
        SHP Saint Helena pound;SLE Sierra Leonean leone;SOS Somali shilling;SRD Surinamese dollar;SSP South Sudanese pound;STN São Tomé dobra;SYP Syrian pound;SZL Swazi lilangeni;THB Thai baht;TJS Tajikistani somoni;
        TMT Turkmenistani manat;TND Tunisian dinar;TOP Tongan paʻanga;TRY Turkish lira;TTD Trinidad and Tobago dollar;TWD New Taiwan dollar;TZS Tanzanian shilling;UAH Ukrainian hryvnia;UGX Ugandan shilling;
        USD US dollar;UYU Uruguayan peso;UZS Uzbekistani som;VES Venezuelan bolívar;VND Vietnamese dong;VUV Vanuatu vatu;WST Samoan tālā;XAF Central African CFA franc;XCD East Caribbean dollar;
        XOF West African CFA franc;XPF CFP franc;YER Yemeni rial;ZAR South African rand;ZMW Zambian kwacha;ZWG Zimbabwe gold
        """.split(';').map { it.trim() }.filter { it.isNotEmpty() }.associate { it.take(3) to it.drop(4) }
    }

    fun of(code: String): SubCurrency = SubCurrency(code, NAMES[code] ?: code, Currencies.sign(code), TONES[code] ?: SubLook.tone(null, code))

    /** The first ones for a blank [text]; [picked] is always among them. Else every one whose code, name or sign has it. */
    fun find(text: String, region: String?, picked: String?): List<SubCurrency> {
        val typed = text.trim().lowercase()
        if (typed.isEmpty()) {
            val first = Currencies.choices(region).take(FIRST)
            return (if (picked == null || picked in first) first else first.dropLast(1) + picked).map(::of)
        }
        val plain = plain(typed)
        return NAMES.keys.map(::of).filter { c ->
            c.code.lowercase().startsWith(typed) || c.sign.lowercase() == typed || plain(c.name.lowercase()).split(' ').let { words -> words.indices.any { i -> words.drop(i).joinToString(" ").startsWith(plain) } }
        }.sortedBy { it.name }
    }

    /** Without accents, the Polish and Nordic ones too. */
    private fun plain(text: String): String = QuickAddParser.fold(text).replace('ł', 'l').replace('ö', 'o').replace('ā', 'a').replace("ʻ", "")
}
