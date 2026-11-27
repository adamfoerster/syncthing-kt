package com.adamfoerster.meshsync.core.data

import assertk.assertThat
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import com.adamfoerster.meshsync.core.data.mapper.toFolderError
import com.adamfoerster.meshsync.core.data.network.HttpClientFactory
import com.adamfoerster.meshsync.core.data.network.SyncthingApi
import com.adamfoerster.meshsync.core.data.network.SyncthingEndpoint
import com.adamfoerster.meshsync.core.domain.model.FolderError
import com.adamfoerster.meshsync.core.domain.util.Result
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test

class SyncthingApiFolderErrorsTest {

    private val json = headersOf(HttpHeaders.ContentType, "application/json")

    private fun api(engine: MockEngine) =
        SyncthingApi(HttpClientFactory.create(SyncthingEndpoint("http://127.0.0.1:8384", "key"), engine))

    @Test
    fun asksForTheFolderErrorsAndKeepsTheCoresOwnText() = runTest {
        val engine = MockEngine { request ->
            assertThat(request.url.encodedPath).isEqualTo("/rest/folder/errors")
            assertThat(request.url.parameters["folder"]).isEqualTo("vault")
            assertThat(request.url.parameters["perpage"]).isEqualTo("100")
            respond(
                """{"folder":"vault","errors":[
                    {"path":".obsidian/workspace.json","error":"permission denied"},
                    {"path":"Mix: Vol. 1.mp3","error":"invalid argument"}
                ],"page":1,"perpage":100}""",
                HttpStatusCode.OK,
                json,
            )
        }
        val result = api(engine).folderErrors("vault", 100)
        val errors = (result as Result.Success).data.errors.orEmpty().map { it.toFolderError() }
        assertThat(errors).isEqualTo(
            listOf(
                FolderError(".obsidian/workspace.json", "permission denied"),
                FolderError("Mix: Vol. 1.mp3", "invalid argument"),
            ),
        )
    }

    @Test
    fun aNullErrorListMeansNothingFailed() = runTest {
        val engine = MockEngine { respond("""{"folder":"vault","errors":null,"page":1,"perpage":100}""", HttpStatusCode.OK, json) }
        val result = api(engine).folderErrors("vault", 100)
        assertThat((result as Result.Success).data.errors.orEmpty()).isEmpty()
    }
}
