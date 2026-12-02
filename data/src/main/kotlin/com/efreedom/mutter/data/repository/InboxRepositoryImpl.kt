package com.efreedom.mutter.data.repository

import com.efreedom.mutter.core.network.SupabaseProvider
import com.efreedom.mutter.data.model.DeletedInboxRow
import com.efreedom.mutter.data.model.InboxRow
import com.efreedom.mutter.data.model.LetterIdsParam
import com.efreedom.mutter.data.model.ReadLetterRow
import com.efreedom.mutter.data.model.TokenParam
import com.efreedom.mutter.data.support.SupabaseErrorMapper
import com.efreedom.mutter.domain.model.DeletedInboxItem
import com.efreedom.mutter.domain.model.InboxItem
import com.efreedom.mutter.domain.repository.InboxRepository
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.rpc
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import javax.inject.Inject

/**
 * iOS InboxRepository 이식. save_to_inbox / get_my_inbox RPC + 받은 편지 삭제함 RPC.
 * `inbox`는 삭제되지 않은 행만 보이는 뷰라(실테이블은 inbox_all) 삭제한 편지는 받은 편지함 질의에서 자동으로 빠진다.
 */
class InboxRepositoryImpl @Inject constructor(
    private val provider: SupabaseProvider,
) : InboxRepository {

    private val client get() = provider.client

    override suspend fun save(token: String) = wrap {
        client.postgrest.rpc("save_to_inbox", TokenParam(token = token))
        Unit
    }

    // 목록과 열람 기록을 함께 받아 안 읽음 여부를 합친다. 열람 기록만 실패하면 목록은 살리고 전부 읽음으로 본다(점이 잘못 뜨지 않게).
    override suspend fun myInbox(): List<InboxItem> = wrap {
        coroutineScope {
            val readIds = async { readLetterIdsOrNull() }
            val rows = client.postgrest.rpc("get_my_inbox").decodeList<InboxRow>()
            val read = readIds.await()
            rows.map { it.toDomain(isRead = read == null || it.letterId in read) }
        }
    }

    /** 내가 본문을 연 편지 id(letter_readers — RLS가 내 행만 돌려준다). 실패하면 null. */
    private suspend fun readLetterIdsOrNull(): Set<String>? = try {
        client.postgrest.from("letter_readers")
            .select(Columns.list("letter_id"))
            .decodeList<ReadLetterRow>()
            .mapTo(HashSet()) { it.letterId }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Throwable) {
        null
    }

    // 삭제는 RPC 없이 inbox 뷰에 직접 delete — 뷰 트리거가 삭제함 보관으로 바꾸고, RLS(inbox_self_rw)가 본인 행으로 한정한다.
    override suspend fun remove(letterIds: List<String>) = wrap {
        if (letterIds.isEmpty()) return@wrap
        client.postgrest.from("inbox")
            .delete {
                filter {
                    if (letterIds.size == 1) eq("letter_id", letterIds.first()) else isIn("letter_id", letterIds)
                }
            }
        Unit
    }

    override suspend fun deletedItems(): List<DeletedInboxItem> = wrap {
        client.postgrest.rpc("get_my_deleted_inbox")
            .decodeList<DeletedInboxRow>()
            .map { it.toDomain() }
    }

    override suspend fun restore(letterIds: List<String>): Int = wrap {
        client.postgrest.rpc("restore_inbox_items", LetterIdsParam(letterIds = letterIds)).decodeAs<Int>()
    }

    override suspend fun purge(letterIds: List<String>): Int = wrap {
        client.postgrest.rpc("purge_inbox_items", LetterIdsParam(letterIds = letterIds)).decodeAs<Int>()
    }

    private inline fun <T> wrap(block: () -> T): T =
        try { block() } catch (e: Throwable) { throw SupabaseErrorMapper.map(e) }
}
