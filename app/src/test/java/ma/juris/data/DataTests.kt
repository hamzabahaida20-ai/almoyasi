package ma.juris.data

import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NotesLogicTest {
    private val laws = mapOf("civil" to "قانون الالتزامات والعقود", "family" to "مدونة الأسرة")
    private fun lawTitle(id: String) = laws[id] ?: ""

    private val a = Note(1_000, "شروط التقادم", "مراجعة الأجل", lawId = "civil", numberKey = "387", number = "المادة 387", updated = 5_000, category = "مراجعة")
    private val b = Note(2_000, "مبادئ المسؤولية", "المسؤولية المدنية", lawId = "civil", numberKey = "124", number = "المادة 124", updated = 3_000, pinned = true)
    private val c = Note(3_000, "ملاحظة عامة", "بلا قانون", updated = 9_000, category = "دراسة")
    private val d = Note(4_000, "الزواج", "شروط عقد الزواج", lawId = "family", updated = 1_000)
    private val all = listOf(a, b, c, d)

    private fun ids(l: List<Note>) = l.map { it.id }

    @Test fun oldNotesWithoutNewFieldsHaveSafeDefaults() {
        val old = Note(7, "t", "b", "civil", "1", "المادة 1", 9)
        assertEquals("", old.category)
        assertEquals(false, old.pinned)
        assertEquals(0L, old.reminderAt)
        assertEquals(7L, old.created)
    }

    @Test fun pinnedAlwaysFirstThenNewest() {
        assertEquals(listOf(2_000L, 4_000L, 3_000L, 1_000L), ids(NotesView.apply(all, "", null, null, NoteSort.NEWEST, false, ::lawTitle)))
    }

    @Test fun oldestAndUpdatedDateOrdering() {
        assertEquals(listOf(2_000L, 1_000L, 3_000L, 4_000L), ids(NotesView.apply(all, "", null, null, NoteSort.OLDEST, false, ::lawTitle)))
        // حسب تاريخ التعديل: الأحدث تعديلاً أولاً (بعد المثبّتة)
        assertEquals(listOf(2_000L, 3_000L, 1_000L, 4_000L), ids(NotesView.apply(all, "", null, null, NoteSort.NEWEST, true, ::lawTitle)))
    }

    @Test fun filtersByCategoryAndLawIncludingNoLaw() {
        assertEquals(listOf(1_000L), ids(NotesView.apply(all, "", "مراجعة", null, NoteSort.NEWEST, false, ::lawTitle)))
        assertEquals(listOf(3_000L), ids(NotesView.apply(all, "", null, "", NoteSort.NEWEST, false, ::lawTitle)))
        assertEquals(listOf(2_000L, 1_000L), ids(NotesView.apply(all, "", null, "civil", NoteSort.NEWEST, false, ::lawTitle)))
    }

    @Test fun searchMatchesTitleBodyLawNameAndArticleNumber() {
        assertEquals(listOf(4_000L), ids(NotesView.apply(all, "الزواج", null, null, NoteSort.NEWEST, false, ::lawTitle)))
        assertEquals(listOf(2_000L, 1_000L), ids(NotesView.apply(all, "الالتزامات", null, null, NoteSort.NEWEST, false, ::lawTitle)))
        assertEquals(listOf(1_000L), ids(NotesView.apply(all, "387", null, null, NoteSort.NEWEST, false, ::lawTitle)))
    }

    @Test fun lawSortGroupsByLawWithNoLawLast() {
        val r = ids(NotesView.apply(all, "", null, null, NoteSort.LAW, false, ::lawTitle))
        assertEquals(2_000L, r.first()) // المثبتة أولاً
        assertEquals(3_000L, r.last())  // بلا قانون في الآخر
    }

    @Test fun counts() {
        assertEquals(3, NotesView.linkedCount(all))
        assertEquals(1, NotesView.pinnedCount(all))
        assertEquals(listOf("دراسة", "مراجعة"), NotesView.categories(all))
    }

    @Test fun formatsDateAndTwoDigitCounts() {
        val cal = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 14, 9, 5, 0) }
        assertEquals("14 ديسمبر 2026", NoteFormat.date(cal.timeInMillis))
        assertTrue(NoteFormat.dateTime(cal.timeInMillis).endsWith("09:05"))
        assertEquals("03", NoteFormat.count2(3))
        assertEquals("24", NoteFormat.count2(24))
    }

    @Test fun textForCopyIncludesReferenceCategoryAndBody() {
        val t = NoteFormat.toText(a, "قانون الالتزامات والعقود")
        assertTrue(t.startsWith("شروط التقادم"))
        assertTrue(t.contains("المرجع: قانون الالتزامات والعقود • المادة 387"))
        assertTrue(t.contains("التصنيف: مراجعة"))
        assertTrue(t.endsWith("مراجعة الأجل"))
    }
}

class NotesMergeTest {
    private fun n(id: Long, body: String, upd: Long) = Note(id, "t$id", body, updated = upd)

    @Test fun keepsLocalOnlyAndAddsBackupOnly() {
        val r = mergeNotes(listOf(n(1, "محلية", 10)), listOf(n(2, "من النسخة", 20)))
        assertEquals(setOf(1L, 2L), r.map { it.id }.toSet())
    }

    @Test fun newerWinsOnSameId() {
        assertEquals("قديمة", mergeNotes(listOf(n(1, "قديمة", 10)), listOf(n(1, "أقدم", 5))).single().body)
        assertEquals("أحدث", mergeNotes(listOf(n(1, "قديمة", 10)), listOf(n(1, "أحدث", 50))).single().body)
    }
}
