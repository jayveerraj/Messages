package com.jayveerraj.messages.linkcheck

import java.util.Locale

/**
 * A bank, wallet, shop, courier or government service that scams pretend to be, with the web
 * addresses it really uses.
 */
data class Brand(
    /** How the app names it: "SBI", "India Post". */
    val name: String,
    /** Words that show up in fake web addresses (`sbi-kyc.xyz`) and in the message text. */
    val tokens: List<String>,
    /** Registrable domains the brand really uses; subdomains of them are fine too. */
    val domains: List<String>,
    /** Words in the message that mean it's about this brand; defaults to [tokens]. */
    val mentions: List<String> = tokens,
)

object Brands {
    val all: List<Brand> = listOf(
        Brand("SBI", listOf("sbi", "onlinesbi", "yonosbi", "sbiyono"), listOf("sbi.co.in", "onlinesbi.sbi", "sbi.bank.in", "sbicard.com", "sbilife.co.in", "sbimf.com", "sbigeneral.in", "onlinesbi.com", "sbi"), listOf("sbi", "state bank", "yono")),
        Brand("HDFC Bank", listOf("hdfc", "hdfcbank"), listOf("hdfcbank.com", "hdfc.com", "hdfc.bank.in", "hdfclife.com", "hdfcergo.com", "hdfcfund.com", "hdfcsec.com", "hdfcbank.net")),
        Brand("ICICI Bank", listOf("icici", "icicibank"), listOf("icicibank.com", "icici.bank.in", "iciciprulife.com", "icicilombard.com", "icicidirect.com", "icicisecurities.com")),
        Brand("Axis Bank", listOf("axisbank"), listOf("axisbank.com", "axis.bank.in", "axismf.com"), listOf("axis bank")),
        Brand("Kotak", listOf("kotak", "kotak811"), listOf("kotak.com", "kotak.bank.in", "kotaksecurities.com", "kotak811.com")),
        Brand("Punjab National Bank", listOf("pnb", "pnbindia", "netpnb"), listOf("pnbindia.in", "netpnb.com", "pnb.bank.in", "pnb.co.in"), listOf("pnb", "punjab national bank")),
        Brand("Bank of Baroda", listOf("bankofbaroda", "bobibanking", "bobworld"), listOf("bankofbaroda.in", "bankofbaroda.com", "bankofbaroda.bank.in", "bobibanking.com", "bobworld.in"), listOf("bank of baroda", "bob world")),
        Brand("Canara Bank", listOf("canarabank", "canara"), listOf("canarabank.com", "canarabank.in", "canarabank.bank.in")),
        Brand("Union Bank", listOf("unionbank", "unionbankofindia"), listOf("unionbankofindia.co.in", "unionbankofindia.bank.in", "unionbankonline.co.in"), listOf("union bank")),
        Brand("Yes Bank", listOf("yesbank"), listOf("yesbank.in", "yes.bank.in"), listOf("yes bank")),
        Brand("IndusInd Bank", listOf("indusind"), listOf("indusind.com", "indusind.bank.in")),
        Brand("IDFC First Bank", listOf("idfc", "idfcfirst"), listOf("idfcfirstbank.com", "idfcfirst.bank.in")),
        Brand("Paytm", listOf("paytm"), listOf("paytm.com", "paytm.in", "paytm.me", "paytmbank.com", "paytmmoney.com", "paytmmall.com")),
        Brand("PhonePe", listOf("phonepe"), listOf("phonepe.com")),
        Brand("Google Pay", listOf("gpay", "googlepay"), listOf("google.com", "g.co", "google.co.in"), listOf("gpay", "google pay")),
        Brand("BHIM UPI", listOf("npci", "bhimupi"), listOf("npci.org.in", "bhimupi.org.in"), listOf("bhim", "npci")),
        Brand("Amazon", listOf("amazon", "amzn"), listOf("amazon.in", "amazon.com", "amazon.co.uk", "amzn.to", "amzn.in", "amzn.eu", "amazonpay.in", "primevideo.com", "media-amazon.com")),
        Brand("Flipkart", listOf("flipkart", "fkrt"), listOf("flipkart.com", "fkrt.it", "fkrt.cc", "fkrt.co", "flipkartwholesale.com", "ekartlogistics.com")),
        Brand("Myntra", listOf("myntra"), listOf("myntra.com", "myntr.it")),
        Brand("Meesho", listOf("meesho"), listOf("meesho.com")),
        Brand("India Post", listOf("indiapost", "ippb", "ippbonline", "speedpost"), listOf("indiapost.gov.in", "ippbonline.com", "ippbonline.bank.in"), listOf("india post", "indiapost", "speed post", "ippb")),
        Brand("IRCTC", listOf("irctc"), listOf("irctc.co.in", "irctc.com", "irctctourism.com")),
        Brand("Aadhaar", listOf("aadhaar", "aadhar", "uidai", "myaadhaar"), listOf("uidai.gov.in")),
        Brand("Income Tax", listOf("incometax", "incometaxindia", "efiling", "itrefund"), listOf("incometax.gov.in", "incometaxindia.gov.in"), listOf("income tax", "incometax", "itr refund")),
        Brand("EPFO", listOf("epfo", "epfindia"), listOf("epfindia.gov.in", "epfo.gov.in"), listOf("epfo", "provident fund", "pf account")),
        Brand("RBI", listOf("rbi", "reservebank"), listOf("rbi.org.in"), listOf("rbi", "reserve bank")),
        Brand("FASTag", listOf("fastag"), listOf("ihmcl.co.in", "ihmcl.com", "npci.org.in", "netc.org.in"), listOf("fastag")),
        Brand("Jio", listOf("jio", "myjio", "jiomart", "jiofiber"), listOf("jio.com", "jiomart.com", "jiocinema.com", "jiohotstar.com", "jiofiber.com", "jiosaavn.com", "jiogames.com", "ril.com")),
        Brand("Airtel", listOf("airtel"), listOf("airtel.in", "airtel.com", "airtelxstream.in", "airtelbank.com", "airtelpaymentsbank.com")),
        Brand("Vi", listOf("myvi", "vodafone", "vodafoneidea"), listOf("myvi.in", "vodafoneidea.com"), listOf("vodafone", "myvi", "vodafone idea")),
        Brand("BSNL", listOf("bsnl"), listOf("bsnl.co.in", "bsnl.in")),
        Brand("LIC", listOf("licindia"), listOf("licindia.in", "licindia.com"), listOf("lic ", "lic policy", "licindia")),
        Brand("WhatsApp", listOf("whatsapp"), listOf("whatsapp.com", "wa.me", "whatsapp.net")),
        Brand("Netflix", listOf("netflix"), listOf("netflix.com")),
        Brand("Blue Dart", listOf("bluedart"), listOf("bluedart.com")),
        Brand("Delhivery", listOf("delhivery"), listOf("delhivery.com")),
        Brand("DTDC", listOf("dtdc"), listOf("dtdc.in", "dtdc.com")),
        Brand("DHL", listOf("dhl"), listOf("dhl.com", "dhl.co.in", "dhl.de")),
        Brand("FedEx", listOf("fedex"), listOf("fedex.com")),
        Brand("PGVCL", listOf("pgvcl"), listOf("pgvcl.com")),
        Brand("UGVCL", listOf("ugvcl"), listOf("ugvcl.com")),
        Brand("MGVCL", listOf("mgvcl"), listOf("mgvcl.com")),
        Brand("DGVCL", listOf("dgvcl"), listOf("dgvcl.com")),
        Brand("Torrent Power", listOf("torrentpower"), listOf("torrentpower.com"), listOf("torrent power")),
        Brand("Adani Electricity", listOf("adanielectricity"), listOf("adanielectricity.com"), listOf("adani electricity")),
        Brand("Tata Power", listOf("tatapower"), listOf("tatapower.com", "tatapower-ddl.com"), listOf("tata power")),
        Brand("MSEDCL", listOf("mahadiscom", "msedcl"), listOf("mahadiscom.in"), listOf("mahadiscom", "msedcl", "mahavitaran")),
    )

    /** Brands this host is an official address of. */
    fun ownerOf(host: String): Brand? = all.firstOrNull { brand -> brand.domains.any { Domains.matches(host, it) } }

    /**
     * The brand an address pretends to be: its name appears in the host (`sbi-kyc.xyz`,
     * `hdfcbank-reward.top`) or does once look-alike characters are read as letters
     * (`hdfcb4nk`, `paytrn`), but it isn't one of the brand's own domains.
     */
    fun impersonated(host: String): Pair<Brand, Boolean>? {
        if (ownerOf(host) != null) return null
        val labels = Domains.registrable(host).let { domain ->
            // The subdomains count too: `sbi.co.in.verify-now.xyz` puts the brand in front.
            host.removeSuffix(domain).split('.') + domain.substringBefore('.')
        }.filter { it.isNotEmpty() && it !in hostingNames }
        val plain = labels.flatMap { it.split('-', '_') }.filter { it.isNotEmpty() }
        findIn(plain)?.let { return it to false }
        val readAs = plain.map { lookalike(it) }
        findIn(readAs)?.let { return it to true }
        return null
    }

    private fun findIn(words: List<String>): Brand? = all.firstOrNull { brand ->
        brand.tokens.any { token -> words.any { word -> contains(word, token) } }
    }

    /**
     * Hosting services whose own name contains a brand (`amazonaws.com`): only the name the
     * customer chose (`sbi-kyc.s3.amazonaws.com`) says who a site pretends to be.
     */
    private val hostingNames = setOf("amazonaws", "cloudfront", "googleapis", "googleusercontent", "azurewebsites", "azureedge")

    /**
     * Names of 3 letters count as a whole word or at the start of one (`sbi`, `sbikyc`), 4 letters
     * also at the end (`netpnb`... `myhdfc`), longer ones anywhere (`hdfcbank` in `xhdfcbankx`).
     */
    private fun contains(word: String, token: String): Boolean = when {
        token.length >= 5 -> word.contains(token)
        token.length == 4 -> word.startsWith(token) || word.endsWith(token)
        else -> word.startsWith(token)
    }

    /** Reads digits and letter pairs that look like letters: `hdfcb4nk` -> `hdfcbank`, `paytrn` -> `paytm`. */
    fun lookalike(word: String): String = word
        .replace("rn", "m").replace("vv", "w").replace("cl", "d")
        .map { c ->
            when (c) {
                '0' -> 'o'
                '1' -> 'i'
                '3' -> 'e'
                '4' -> 'a'
                '5' -> 's'
                '7' -> 't'
                '8' -> 'b'
                else -> c
            }
        }.joinToString("")

    /** Brands the message text talks about ("Dear SBI customer", "your India Post parcel"). */
    fun mentionedIn(text: String): List<Brand> {
        val lower = " " + text.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9 ]"), " ") + " "
        return all.filter { brand ->
            brand.mentions.any { mention ->
                val m = mention.trim()
                m.isNotEmpty() && lower.contains(" $m ")
            }
        }
    }
}
