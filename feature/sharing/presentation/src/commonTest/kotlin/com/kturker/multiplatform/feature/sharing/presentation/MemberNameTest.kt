package com.kturker.multiplatform.feature.sharing.presentation

import com.kturker.multiplatform.core.api.Member
import com.kturker.multiplatform.core.api.Role
import com.kturker.multiplatform.feature.sharing.presentation.ui.members.shownName
import kotlin.test.Test
import kotlin.test.assertEquals

private const val UNNAMED = "Member"

private fun member(displayName: String?, email: String?) =
    Member(userId = "u2", displayName = displayName, email = email, role = Role.EDITOR, joinedAt = 0L)

class MemberNameTest {
    @Test
    fun theDisplayNameComesFirst() {
        assertEquals("Ada", member(displayName = "Ada", email = "ada@example.com").shownName(UNNAMED))
    }

    @Test
    fun withoutANameTheEmailIsShown() {
        assertEquals("ada@example.com", member(displayName = " ", email = "ada@example.com").shownName(UNNAMED))
    }

    // The server hides other members' emails unless the caller may see them (MEMBER_EMAILS_VISIBLE_TO): the name
    // alone, and a row that is never blank
    @Test
    fun aHiddenEmailShowsTheNameOrTheUnnamedLabel() {
        assertEquals("Ada", member(displayName = "Ada", email = null).shownName(UNNAMED))
        assertEquals(UNNAMED, member(displayName = null, email = null).shownName(UNNAMED))
    }
}
