// AI-generated sections: written with Claude Code (Anthropic) and GitHub Copilot (ChatGPT Luna 6),
// and reviewed by Savit and Carter: verifying access tokens on POST /session, saving swipes and
// match decisions, and starting the similarity job. The rest was written by the team. See the
// GenAI section of the README.

import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.*
import io.ktor.server.cio.*
import io.ktor.server.engine.*
import io.ktor.server.response.respondText
import io.ktor.server.routing.*
import io.ktor.server.websocket.*
import io.ktor.websocket.*
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.MemorySessionManager
import io.github.jan.supabase.postgrest.Postgrest
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import java.io.File
import kotlinx.coroutines.launch
private val lenientJson = Json { ignoreUnknownKeys = true }

fun Application.module(
    restaurantRepository: RestaurantRepository,
    sessionManager: SessionManager,
    accountVerifier: AccountVerifier,
    swipeRepository: SwipeRepository = NoOpSwipeRepository
) {
    install(WebSockets)
    val recommendationEngine = RecommendationEngine()
    val tasteStore = TasteStore(swipeRepository, restaurantRepository)
    val similarityJob = SimilarityJob(swipeRepository)
    launch { similarityJob.runForever() }

    routing {

        post("/session") {
            val token = bearerToken(call.request.headers[HttpHeaders.Authorization])
            val accountId = when (val verification = accountVerifier.verify(token)) {
                is Verification.Verified -> verification.accountId
                Verification.Rejected -> return@post call.respondText(
                    "Sign-in token missing or invalid",
                    ContentType.Text.Plain,
                    HttpStatusCode.Unauthorized
                )
                Verification.Unavailable -> return@post call.respondText(
                    "Couldn't verify your sign-in. Try again in a moment.",
                    ContentType.Text.Plain,
                    HttpStatusCode.ServiceUnavailable
                )
            }
            sessionManager.takeActiveAccountConnection(accountId)?.let { connection ->
                try {
                    connection.sendMessage(Message.AccountSessionReplaced)
                    connection.close(
                        CloseReason(
                            CloseReason.Codes.NORMAL,
                            "Signed in from another app instance"
                        )
                    )
                } catch (e: Exception) {
                    println("Unable to close previous connection for account $accountId: ${e.message}")
                }
            }
            val session = sessionManager.createSession()
            call.respondText(session.id, ContentType.Text.Plain, HttpStatusCode.Created)
        }

        get("/locations") {
            try {
                val locations = restaurantRepository.loadLocations()
                call.respondText(
                    lenientJson.encodeToString(locations),
                    ContentType.Application.Json
                )
            } catch (e: Exception) {
                call.respondText(
                    "Unable to load locations: ${e.message}",
                    ContentType.Text.Plain,
                    HttpStatusCode.InternalServerError
                )
            }
        }

        get("/seed") {
            try {
                val candidateFiles = listOf(
                    File("~Scripts/kw_restaurants.json"),
                    File("../~Scripts/kw_restaurants.json")
                )
                val jsonFile = candidateFiles.firstOrNull { it.isFile }
                    ?: return@get call.respondText("Error: ~Scripts/kw_restaurants.json not found")

                val items = lenientJson.decodeFromString<List<Location>>(jsonFile.readText())
                restaurantRepository.insertLocations(items)
                call.respondText("Successfully seeded ${items.size} locations into Supabase!")
            } catch (e: Exception) {
                call.respondText(
                    "Error seeding database: ${e.message}",
                    ContentType.Text.Plain,
                    HttpStatusCode.InternalServerError
                )
            }
        }

        webSocket("/session/{id}") {
            val sessionId = call.parameters["id"] ?: return@webSocket
            val session = sessionManager.getSession(sessionId)
            if (session == null) {
                sendMessage(Message.Error("Session not found"))
                close(CloseReason(CloseReason.Codes.CANNOT_ACCEPT, "Session not found"))
                return@webSocket
            }
            if (synchronized(session) { session.ended }) return@webSocket

            synchronized(session) {
                session.connections.add(this)
            }
            val socket = SessionSocket(
                this,
                session,
                sessionManager,
                recommendationEngine,
                restaurantRepository,
                swipeRepository,
                accountVerifier,
                tasteStore,
                similarity = { similarityJob.current },
                backgroundScope = this@module
            )

            try {
                for (frame in incoming) {
                    when (frame) {
                        is Frame.Text -> {
                            val message = try {
                                Message.decode(frame.readText())
                            } catch (e: Exception) {
                                println("Malformed message from session $sessionId: ${e.message}")
                                continue
                            }

                            when (message) {
                                is Message.Join -> socket.onJoin(message)
                                is Message.UpdateFilters -> socket.onUpdateFilters(message)
                                is Message.StartSession -> socket.onStart()
                                is Message.MatchDecision -> socket.onMatchDecision(message)
                                is Message.Swipe -> socket.onSwipe(message)
                                is Message.ExpandSearch -> socket.onExpandSearch(message)
                                Message.PickBestMatch -> socket.onPickBestMatch()

                                // Server doesn't expect to receive these from clients
                                is Message.DeckDelivery,
                                is Message.DeckReordered,
                                is Message.DeckExhausted,
                                is Message.MatchFound,
                                is Message.SessionEnded,
                                is Message.AccountSessionReplaced,
                                is Message.SessionContinued,
                                is Message.Error,
                                is Message.LobbyUpdate,
                                is Message.SessionStarted,
                                is Message.AuthRejected,
                                is Message.JoinAccepted -> socket.onUnexpected(message)
                            }
                        } else -> {}
                    }
                }
            } finally {
                socket.onDisconnect()
            }
        }
    }
}

fun main() {
    val port = System.getenv("PORT")?.toIntOrNull()
    val supabase = createSupabaseClient(
        supabaseUrl = Secrets.supabaseUrl,
        supabaseKey = Secrets.supabasePublishableKey
    ) {
        install(Postgrest)
        install(Auth) {
            // The server only checks other people's tokens, so it never holds a session of its own.
            // Desktop clients on the same machine save theirs in shared Java Preferences, and loading
            // that here would make the server act as (and keep refreshing) whoever signed in last.
            autoLoadFromStorage = false
            autoSaveToStorage = false
            alwaysAutoRefresh = false
            sessionManager = MemorySessionManager()
        }
    }
    val restaurantRepository = CachedRestaurantRepository(SupabaseRestaurantRepository(supabase))
    val sessionManager = SessionManager()
    val swipeRepository = serviceRoleKey()?.let { key ->
        SupabaseSwipeRepository(
            createSupabaseClient(supabaseUrl = Secrets.supabaseUrl, supabaseKey = key) {
                install(Postgrest)
            }
        )
    } ?: NoOpSwipeRepository.also {
        println("No Supabase service-role key found; swipes won't be saved")
    }

    embeddedServer(
        CIO,
        port = port?: 8080,
        module = { module(restaurantRepository, sessionManager, SupabaseAccountVerifier(supabase), swipeRepository) }
    ).start(wait = true)
}

/**
 * Reads the service-role key at runtime, from the environment (as on Render) or a local .env.
 * It's kept out of the generated Secrets because the client builds share that file.
 */
private fun serviceRoleKey(): String? {
    System.getenv("SUPABASE_SERVICE_ROLE_KEY")?.takeIf { it.isNotBlank() }?.let { return it }
    val envFile = listOf(File(".env"), File("../.env")).firstOrNull { it.isFile } ?: return null
    return envFile.readLines()
        .map(String::trim)
        .firstOrNull { it.startsWith("supabase-service-role-key=") }
        ?.substringAfter('=')
        ?.trim()
        ?.trim('"', '\'')
        ?.takeIf { it.isNotBlank() }
}
