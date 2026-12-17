package ma.juris.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArabicTextTest {
    @Test fun normalizationIgnoresDiacriticsAndHamza() {
        assertEquals(ArabicText.normalize("إجراءات"), ArabicText.normalize("اجراءات"))
        assertEquals(ArabicText.normalize("الأسرة"), ArabicText.normalize("الاسره"))
        assertEquals(ArabicText.normalize("على"), ArabicText.normalize("علي"))
        assertEquals("الماده 123", ArabicText.normalize("المادة ١٢٣"))
    }

    @Test fun articleKeysAreUnified() {
        assertEquals("12", ArabicText.articleKey("المادة 12"))
        assertEquals("12", ArabicText.articleKey("١٢"))
        assertEquals("12 مكرر", ArabicText.articleKey("12 مكررة"))
        assertEquals("12 مكرر", ArabicText.articleKey("12مكرر"))
        assertEquals("304", ArabicText.articleKey("الفصل ٣٠٤"))
    }

    @Test fun snippetHighlightsMatchDespiteDiacritics() {
        val text = "تَسْقُطُ الدعوى بالتقادم بعد مرور المدة القانونية."
        val sn = ArabicText.snippet(text, ArabicText.terms("التقادم"))
        assertTrue(sn.highlights.isNotEmpty())
        assertTrue(sn.highlights.all { ArabicText.normalize(sn.text.substring(it.first, it.last + 1)).contains("التقادم") })
    }

    @Test fun excerptCutsAtWordBoundary() {
        assertEquals("a b c", ArabicText.excerpt("a b c", 3))
        assertEquals("a b …", ArabicText.excerpt("a b c d", 2))
    }

    @Test fun searchToleratesLamAlefInversionFromPdfExtraction() {
        assertEquals(ArabicText.normalize("لا يجوز"), ArabicText.normalize("ال يجوز"))
        assertEquals(ArabicText.normalize("إصلاح"), ArabicText.normalize("إصالح"))
        assertEquals(ArabicText.normalize("لأحكام"), ArabicText.normalize("ألحكام"))
    }
}

class ArticleCounterTest {
    @Test fun repeatedAndSubArticlesFollowTheirBaseNumber() {
        assertEquals(4, ArticleCounter.count(listOf("1", "2", "2 مكرر", "3", "4", "4-1", "4.2")))
    }

    @Test fun manySubArticlesDoNotAddToTheOfficialCount() {
        // مثل الالتزامات والعقود: الفصل 65 له فصول فرعية كثيرة، والعدد الرسمي هو أعلى رقم.
        val nums = (1..3).map { it.toString() } + (1..25).map { "2-$it" }
        assertEquals(3, ArticleCounter.count(nums))
    }

    @Test fun officialCountIsHighestNumberEvenWithGaps() {
        // فصول ملغاة غير موجودة في النص (مثل 289-291 في القانون الجنائي): العدد الرسمي أعلى رقم.
        assertEquals(612, ArticleCounter.count(listOf("1", "288", "292", "612")))
    }

    @Test fun nonNumericSectionsAreIgnored() {
        assertEquals(2, ArticleCounter.count(listOf("تصدير", "1", "2")))
    }

    @Test fun arabicDigitsAndBaseNumber() {
        assertEquals(2, ArticleCounter.count(listOf("١", "٢")))
        assertEquals("12", ArticleCounter.baseNumber("12 مكرر"))
        assertNull(ArticleCounter.baseNumber("تصدير"))
    }

    @Test fun neverZeroForNonEmptyLaw() {
        assertEquals(1, ArticleCounter.count(listOf("تصدير")))
        assertEquals(0, ArticleCounter.count(emptyList()))
    }
}

class LawCategoriesTest {
    private val allIds = listOf(
        "civil-procedure", "obligations-contracts", "family-code", "labor-code", "land-registration-dahir", "real-rights-code",
        "constitution", "advocacy-law", "commercial-code", "insurance-code", "criminal-procedure", "adoul-profession-law",
        "penal-code", "notary-profession-law", "highway-code-law-52-05", "urbanisme-12-90", "co-ownership-law",
        "lease-to-own-law", "expropriation-law", "decree-2-19-409-urbanism-control", "decree-2-23-101-agency-register",
        "soulalyate-guardianship-decree", "civil-status-law", "rental-law", "public-procurement-decree-2-22-431",
    )

    @Test fun everyBundledLawBelongsToExactlyOneCategory() {
        val flat = groupByCategory(allIds) { it }.flatMap { it.second }
        assertEquals(allIds.size, flat.size)
        assertEquals(allIds.toSet(), flat.toSet())
    }

    @Test fun realEstateCategoryHasTheTenPropertyLawsInDefinedOrder() {
        val re = groupByCategory(allIds) { it }.first { it.first.id == "real-estate" }.second
        assertEquals(10, re.size)
        assertEquals("land-registration-dahir", re.first())
        assertTrue("rental-law" in re)
        assertTrue("civil-status-law" !in re)
    }

    @Test fun unknownLawsFallIntoOtherAndEmptyCategoriesAreHidden() {
        val g = groupByCategory(listOf("penal-code", "brand-new-law")) { it }
        assertEquals(listOf("criminal", "other"), g.map { it.first.id })
        assertEquals(listOf("brand-new-law"), g.first { it.first.id == "other" }.second)
    }
}

class LawOrderingTest {
    private data class L(val id: String, val n: Int)
    private val laws = listOf(L("a", 10), L("b", 300), L("c", 10), L("d", 50))
    private fun ord(mode: Int, manual: List<String> = emptyList()) =
        LawOrdering.order(laws, mode, manual, { it.id }, { it.n }).map { it.id }

    @Test fun defaultKeepsOrder() = assertEquals(listOf("a", "b", "c", "d"), ord(LawOrdering.DEFAULT))

    @Test fun byCountIsDescendingAndStableOnTies() = assertEquals(listOf("b", "d", "a", "c"), ord(LawOrdering.BY_COUNT))

    @Test fun manualFollowsSavedAndAppendsNewOnes() =
        assertEquals(listOf("d", "a", "b", "c"), ord(LawOrdering.MANUAL, listOf("d", "a", "gone")))

    @Test fun moveSwapsAndStopsAtEdges() {
        val ids = listOf("a", "b", "c")
        assertEquals(listOf("b", "a", "c"), LawOrdering.move(ids, "b", -1))
        assertEquals(listOf("a", "c", "b"), LawOrdering.move(ids, "b", 1))
        assertEquals(ids, LawOrdering.move(ids, "a", -1))
        assertEquals(ids, LawOrdering.move(ids, "c", 1))
    }
}

class LawShortcutsTest {
    private val ids = listOf("a", "b", "c", "d", "e", "f")

    @Test fun autoOrdersByUseThenFillsInDefaultOrder() {
        assertEquals(listOf("c", "b", "a", "d"), LawShortcuts.pick(ids, true, "", "b:2,c:5", 4))
    }

    @Test fun autoWithoutUseFollowsDefaultOrder() {
        assertEquals(listOf("a", "b", "c"), LawShortcuts.pick(ids, true, "", "", 3))
    }

    @Test fun manualKeepsOrderAndDropsUnknown() {
        assertEquals(listOf("d", "a"), LawShortcuts.pick(ids, false, "d,zzz,a", "", 4))
    }

    @Test fun useRoundTrip() {
        val m = LawShortcuts.parseUse("x-y:3,b:1,bad,c:x")
        assertEquals(mapOf("x-y" to 3, "b" to 1), m)
        assertEquals("x-y:3,b:1", LawShortcuts.encodeUse(m))
    }
}

class LawTitlesTest {
    @Test fun longTitlesLosePrefix() {
        assertEquals("المسطرة المدنية", shortenLawTitle("قانون المسطرة المدنية"))
        assertEquals("تنظيم مهنة المحاماة", shortenLawTitle("قانون تنظيم مهنة المحاماة"))
        assertEquals("مراقبة وزجر المخالفات في التعمير والبناء", shortenLawTitle("مرسوم مراقبة وزجر المخالفات في التعمير والبناء"))
    }

    @Test fun shortOrUnprefixedTitlesStay() {
        assertEquals("قانون الكراء", shortenLawTitle("قانون الكراء"))
        assertEquals("مدونة الأسرة", shortenLawTitle("مدونة الأسرة"))
        assertEquals("القانون الجنائي", shortenLawTitle("القانون الجنائي"))
        assertEquals("نزع الملكية لأجل المنفعة العامة", shortenLawTitle("نزع الملكية لأجل المنفعة العامة"))
    }
}

class TextDiffTest {
    @Test fun identicalIgnoringDiacriticsAndPunctuation() {
        val r = TextDiff.diff("يسقط الحق بِالتَّقَادُمِ.", "يسقط الحق بالتقادم")
        assertTrue(r.identical)
        assertEquals(100, r.similarity)
    }

    @Test fun detectsChangedWords() {
        val r = TextDiff.diff("مدة التقادم خمس سنوات", "مدة التقادم عشر سنوات")
        assertEquals(1, r.removed)
        assertEquals(1, r.added)
        assertEquals(listOf("خمس"), r.left.filter { it.changed }.map { it.text.trim() })
        assertEquals(listOf("عشر"), r.right.filter { it.changed }.map { it.text.trim() })
    }

    @Test fun insertionOnly() {
        val r = TextDiff.diff("أ ب ج", "أ ب د ج")
        assertEquals(0, r.removed)
        assertEquals(1, r.added)
    }

    @Test fun rebuildsOriginalText() {
        val a = "الأول\nالثاني  الثالث"
        val r = TextDiff.diff(a, "الأول الرابع")
        assertEquals(a, r.left.joinToString("") { it.text })
    }

    @Test fun emptyInputs() {
        assertEquals(100, TextDiff.diff("", "").similarity)
        assertEquals(0, TextDiff.diff("", "كلمة").similarity)
    }
}
