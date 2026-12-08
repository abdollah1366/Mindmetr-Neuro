package ir.mindmetr.neuro

import ir.mindmetr.neuro.model.Refresh
import ir.mindmetr.neuro.network.neuroApi
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test

class ApiContractTest {
    @Test fun publishedCatalogAndRefreshUseBackendWireNames() = runBlocking {
        MockWebServer().use { server ->
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                val request = chain.request()
                val base = server.url("/")
                val local = request.url.newBuilder()
                    .scheme(base.scheme).host(base.host).port(base.port).build()
                chain.proceed(request.newBuilder().url(local).build())
            }.build()
            val api = neuroApi("https://neuro.mindmetr.ir/api/v1/", client, false)
            server.enqueue(MockResponse().setBody(
                """{"items":[{"id":"ect","kind":"module","parent_id":null,"title":"ECT","title_en":"ECT","body":"","version":2,"state":"published"}],"next_offset":50}"""
            ))
            assertEquals(2, api.content(0).items.single().version)
            assertEquals("/api/v1/content?offset=0", server.takeRequest().path)
            server.enqueue(MockResponse().setBody(
                """{"access_token":"access","refresh_token":"rotated","account_id":"account"}"""
            ))
            assertEquals("rotated", api.refresh(Refresh("previous")).execute().body()?.refresh)
            val request = server.takeRequest()
            assertEquals("/api/v1/auth/refresh", request.path)
            assertEquals("""{"refresh_token":"previous"}""", request.body.readUtf8())
        }
    }

    @Test fun productionRejectsCleartextBaseUrl() {
        assertThrows(IllegalArgumentException::class.java) {
            neuroApi("http://neuro.mindmetr.ir/api/v1/", OkHttpClient(), false)
        }
    }
}
