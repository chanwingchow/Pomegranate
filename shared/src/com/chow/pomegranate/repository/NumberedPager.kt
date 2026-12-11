package com.chow.pomegranate.repository

import androidx.paging.LoadState
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingSource
import androidx.paging.PagingState
import androidx.paging.asItemSnapshotListFlow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/**
 * 以学校接口的一整页为 Paging 的一个元素，保留总页数、学期、日期范围等元数据。
 * 页面滚动和本地筛选共用同一条流，查询条件改变时创建新的 Pager。
 */
internal class NumberedPager<T : Any>(private val scope: CoroutineScope) {
    private data class Page<T>(val index: Int, val data: T)

    private var stream: Job? = null
    private var pager: Pager<Int, Page<T>>? = null
    private var results = Channel<Result<Page<T>>>(Channel.BUFFERED)
    private var retry = false
    private var expected = -1

    fun reset() {
        stream?.cancel()
        results.cancel()
        pager = null
        expected = -1
        retry = false
    }

    suspend fun load(
        index: Int,
        refresh: Boolean,
        hasNext: (Int, T) -> Boolean,
        fetch: suspend (Int) -> T,
    ): T {
        val current = pager
        if (refresh || current == null || expected != index) {
            reset()
            val output = Channel<Result<Page<T>>>(Channel.BUFFERED)
            results = output
            val next = Pager(
                config = PagingConfig(pageSize = 1, initialLoadSize = 1, prefetchDistance = 1,
                    enablePlaceholders = false, maxSize = 3),
                initialKey = index,
            ) {
                object : PagingSource<Int, Page<T>>() {
                    override fun getRefreshKey(state: PagingState<Int, Page<T>>): Int? = null

                    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, Page<T>> {
                        val key = params.key ?: index
                        return try {
                            val value = fetch(key)
                            LoadResult.Page(
                                data = listOf(Page(key, value)), prevKey = null,
                                nextKey = (key + 1).takeIf { hasNext(key, value) },
                            )
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            LoadResult.Error(failure)
                        }
                    }
                }
            }
            pager = next
            stream = scope.launch {
                var previous = -1
                next.flow.asItemSnapshotListFlow { states ->
                    val error = states.refresh as? LoadState.Error ?: states.append as? LoadState.Error
                    if (error != null) output.trySend(Result.failure(error.error))
                }.collect { snapshot ->
                    val page = snapshot.items.lastOrNull() ?: return@collect
                    if (previous != page.index) {
                        previous = page.index
                        output.send(Result.success(page))
                    }
                }
            }.also { job -> job.invokeOnCompletion { output.close(it) } }
        } else if (retry) current.retry() else current.append()

        val channel = results
        val result = try {
            channel.receive()
        } catch (cancelled: CancellationException) {
            if (channel === results) reset()
            throw cancelled
        }
        retry = result.isFailure
        expected = index
        val page = result.getOrThrow()
        check(page.index == index)
        expected = if (hasNext(index, page.data)) index + 1 else -1
        return page.data
    }
}
