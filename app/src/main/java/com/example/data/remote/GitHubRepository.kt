package com.example.data.remote

import android.util.Base64
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.io.OutputStream
import java.util.concurrent.TimeUnit

data class AutoPrResult(
    val branchName: String,
    val commitSha: String,
    val pullRequest: GitHubPullRequest
)

class GitHubRepository {
    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val okHttp: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val request = chain.request().newBuilder()
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .header("User-Agent", "ForgeMesh-Android")
                .build()
            chain.proceed(request)
        }
        .addInterceptor(HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC
        })
        .build()

    private val api: GitHubApi = Retrofit.Builder()
        .baseUrl("https://api.github.com/")
        .client(okHttp)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(GitHubApi::class.java)

    private fun bearerOrNull(token: String): String? =
        token.trim().takeIf { it.isNotEmpty() }?.let { "Bearer $it" }

    private fun requireBearer(token: String): String =
        bearerOrNull(token) ?: throw IllegalStateException(
            "GitHub Personal Access Token required. Add one in Modules."
        )

    private fun splitRepo(fullName: String): Pair<String, String> {
        val parts = fullName.trim().removePrefix("https://github.com/").removeSuffix(".git").split("/")
        require(parts.size >= 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
            "Use format owner/repository (e.g. square/okhttp)."
        }
        return parts[0] to parts[1]
    }

    private fun <T> Response<T>.unwrapOrThrow(): T {
        if (isSuccessful) {
            return body() ?: throw IllegalStateException("GitHub returned an empty response.")
        }
        val err = errorBody()?.string()?.take(240).orEmpty()
        throw IllegalStateException("GitHub API ${code()}: ${message()}${if (err.isNotBlank()) " — $err" else ""}")
    }

    suspend fun verifyUser(token: String): Result<GitHubUser> = runCatching {
        api.getAuthenticatedUser(requireBearer(token)).unwrapOrThrow()
    }

    suspend fun listMyRepos(token: String): Result<List<GitHubRepo>> = runCatching {
        api.listUserRepos(requireBearer(token)).unwrapOrThrow()
    }

    suspend fun getRepo(token: String, fullName: String): Result<GitHubRepo> = runCatching {
        val (owner, repo) = splitRepo(fullName)
        api.getRepo(bearerOrNull(token), owner, repo).unwrapOrThrow()
    }

    suspend fun listBranches(token: String, fullName: String): Result<List<GitHubBranch>> = runCatching {
        val (owner, repo) = splitRepo(fullName)
        api.listBranches(bearerOrNull(token), owner, repo).unwrapOrThrow()
    }

    suspend fun listDirectory(
        token: String,
        fullName: String,
        path: String,
        branch: String
    ): Result<List<GitHubContentItem>> = runCatching {
        val (owner, repo) = splitRepo(fullName)
        val cleanPath = path.trim('/').trim()
        api.getContentsList(bearerOrNull(token), owner, repo, cleanPath, branch)
            .unwrapOrThrow()
            .sortedWith(compareBy<GitHubContentItem> { it.type != "dir" }.thenBy { it.name.lowercase() })
    }

    suspend fun readFile(
        token: String,
        fullName: String,
        path: String,
        branch: String
    ): Result<Pair<GitHubContentItem, String>> = runCatching {
        val (owner, repo) = splitRepo(fullName)
        val item = api.getFileContent(bearerOrNull(token), owner, repo, path.trim('/'), branch)
            .unwrapOrThrow()
        val raw = item.content.orEmpty().replace("\n", "")
        val decoded = if (raw.isNotEmpty() && item.encoding.equals("base64", ignoreCase = true)) {
            String(Base64.decode(raw, Base64.DEFAULT), Charsets.UTF_8)
        } else {
            raw
        }
        item to decoded
    }

    suspend fun createBranchCommitAndPr(
        token: String,
        fullName: String,
        baseBranch: String,
        newBranch: String,
        filePath: String,
        newContent: String,
        commitMessage: String,
        prTitle: String,
        prBody: String
    ): Result<AutoPrResult> = runCatching {
        val auth = requireBearer(token)
        val (owner, repo) = splitRepo(fullName)
        val cleanBranch = newBranch
            .trim()
            .replace(Regex("[^a-zA-Z0-9._/-]"), "-")
            .ifBlank { "ai-fix-${System.currentTimeMillis() % 100000}" }

        // 1. Resolve base branch commit SHA
        val baseRef = api.getBranchRef(auth, owner, repo, baseBranch).unwrapOrThrow()

        // 2. Create new branch ref
        api.createRef(
            auth = auth,
            owner = owner,
            repo = repo,
            body = CreateRefRequest(ref = "refs/heads/$cleanBranch", sha = baseRef.refObject.sha)
        ).unwrapOrThrow()

        // 3. Look up existing file SHA if updating an existing file
        val cleanPath = filePath.trim('/')
        val existingSha = runCatching {
            api.getFileContent(auth, owner, repo, cleanPath, cleanBranch).body()?.sha
        }.getOrNull()

        // 4. Commit updated content directly to the new branch
        val encoded = Base64.encodeToString(newContent.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        val putResp = api.putFileContent(
            auth = auth,
            owner = owner,
            repo = repo,
            path = cleanPath,
            body = PutContentRequest(
                message = commitMessage,
                content = encoded,
                branch = cleanBranch,
                sha = existingSha
            )
        ).unwrapOrThrow()

        // 5. Open Pull Request targeting base branch
        val pr = api.createPullRequest(
            auth = auth,
            owner = owner,
            repo = repo,
            body = CreatePullRequestBody(
                title = prTitle,
                body = prBody,
                head = cleanBranch,
                base = baseBranch
            )
        ).unwrapOrThrow()

        AutoPrResult(
            branchName = cleanBranch,
            commitSha = putResp.commit?.sha.orEmpty(),
            pullRequest = pr
        )
    }

    suspend fun commitFileDirectly(
        token: String,
        fullName: String,
        branch: String,
        filePath: String,
        content: String,
        commitMessage: String
    ): Result<PutContentResponse> = runCatching {
        val auth = requireBearer(token)
        val (owner, repo) = splitRepo(fullName)
        val cleanPath = filePath.trim('/')
        val existingSha = runCatching {
            api.getFileContent(auth, owner, repo, cleanPath, branch).body()?.sha
        }.getOrNull()
        val encoded = Base64.encodeToString(content.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        api.putFileContent(
            auth = auth,
            owner = owner,
            repo = repo,
            path = cleanPath,
            body = PutContentRequest(
                message = commitMessage,
                content = encoded,
                branch = branch,
                sha = existingSha
            )
        ).unwrapOrThrow()
    }

    suspend fun listPullRequests(
        token: String,
        fullName: String,
        state: String = "open"
    ): Result<List<GitHubPullRequest>> = runCatching {
        val (owner, repo) = splitRepo(fullName)
        api.listPullRequests(bearerOrNull(token), owner, repo, state).unwrapOrThrow()
    }

    suspend fun listPullFiles(
        token: String,
        fullName: String,
        pullNumber: Int
    ): Result<List<GitHubPrFile>> = runCatching {
        val (owner, repo) = splitRepo(fullName)
        api.listPullFiles(bearerOrNull(token), owner, repo, pullNumber).unwrapOrThrow()
    }

    suspend fun postReview(
        token: String,
        fullName: String,
        pullNumber: Int,
        body: String,
        event: String
    ): Result<ReviewResponse> = runCatching {
        val auth = requireBearer(token)
        val (owner, repo) = splitRepo(fullName)
        val safeEvent = when (event.uppercase()) {
            "APPROVE", "REQUEST_CHANGES", "COMMENT" -> event.uppercase()
            else -> "COMMENT"
        }
        api.createReview(
            auth = auth,
            owner = owner,
            repo = repo,
            pullNumber = pullNumber,
            body = CreateReviewRequest(body = body, event = safeEvent)
        ).unwrapOrThrow()
    }

    suspend fun mergePullRequest(
        token: String,
        fullName: String,
        pullNumber: Int,
        commitTitle: String,
        method: String = "squash"
    ): Result<MergePullResponse> = runCatching {
        val auth = requireBearer(token)
        val (owner, repo) = splitRepo(fullName)
        api.mergePullRequest(
            auth = auth,
            owner = owner,
            repo = repo,
            pullNumber = pullNumber,
            body = MergePullRequestBody(commitTitle = commitTitle, mergeMethod = method)
        ).unwrapOrThrow()
    }

    suspend fun listWorkflows(token: String, fullName: String): Result<List<GitHubWorkflow>> = runCatching {
        val (owner, repo) = splitRepo(fullName)
        api.listWorkflows(bearerOrNull(token), owner, repo).unwrapOrThrow().workflows
    }

    suspend fun triggerWorkflow(
        token: String,
        fullName: String,
        workflowId: Long,
        ref: String
    ): Result<Unit> = runCatching {
        val auth = requireBearer(token)
        val (owner, repo) = splitRepo(fullName)
        val resp = api.dispatchWorkflow(auth, owner, repo, workflowId, DispatchWorkflowBody(ref))
        if (!resp.isSuccessful) {
            val err = resp.errorBody()?.string()?.take(200).orEmpty()
            throw IllegalStateException("GitHub Actions ${resp.code()}: ${resp.message()} $err")
        }
    }

    suspend fun listWorkflowRuns(
        token: String,
        fullName: String
    ): Result<List<GitHubWorkflowRun>> = runCatching {
        val (owner, repo) = splitRepo(fullName)
        api.listWorkflowRuns(bearerOrNull(token), owner, repo).unwrapOrThrow().workflowRuns
    }

    suspend fun listRunArtifacts(
        token: String,
        fullName: String,
        runId: Long
    ): Result<List<GitHubArtifact>> = runCatching {
        val (owner, repo) = splitRepo(fullName)
        api.listRunArtifacts(bearerOrNull(token), owner, repo, runId).unwrapOrThrow().artifacts
    }

    suspend fun listRunJobs(
        token: String,
        fullName: String,
        runId: Long
    ): Result<List<GitHubJob>> = runCatching {
        val (owner, repo) = splitRepo(fullName)
        api.listRunJobs(bearerOrNull(token), owner, repo, runId).unwrapOrThrow().jobs
    }

    suspend fun listIssues(
        token: String,
        fullName: String,
        state: String = "all"
    ): Result<List<GitHubIssue>> = runCatching {
        val (owner, repo) = splitRepo(fullName)
        api.listIssues(bearerOrNull(token), owner, repo, state)
            .unwrapOrThrow()
            .filter { it.pullRequest == null }
    }

    suspend fun createIssue(
        token: String,
        fullName: String,
        title: String,
        body: String
    ): Result<GitHubIssue> = runCatching {
        val auth = requireBearer(token)
        val (owner, repo) = splitRepo(fullName)
        api.createIssue(auth, owner, repo, CreateIssueRequest(title = title.trim(), body = body.trim()))
            .unwrapOrThrow()
    }

    suspend fun updateIssueState(
        token: String,
        fullName: String,
        issueNumber: Int,
        state: String
    ): Result<GitHubIssue> = runCatching {
        val auth = requireBearer(token)
        val (owner, repo) = splitRepo(fullName)
        api.patchIssue(auth, owner, repo, issueNumber, PatchIssueRequest(state = state))
            .unwrapOrThrow()
    }

    suspend fun listReleases(
        token: String,
        fullName: String
    ): Result<List<GitHubRelease>> = runCatching {
        val (owner, repo) = splitRepo(fullName)
        api.listReleases(bearerOrNull(token), owner, repo).unwrapOrThrow()
    }

    suspend fun createRelease(
        token: String,
        fullName: String,
        tagName: String,
        name: String,
        body: String,
        prerelease: Boolean = false
    ): Result<GitHubRelease> = runCatching {
        val auth = requireBearer(token)
        val (owner, repo) = splitRepo(fullName)
        api.createRelease(
            auth,
            owner,
            repo,
            CreateReleaseRequest(
                tagName = tagName.trim(),
                name = name.trim().ifBlank { tagName.trim() },
                body = body.trim(),
                prerelease = prerelease
            )
        ).unwrapOrThrow()
    }

    /**
     * Streams a GitHub Actions artifact ZIP directly into a user-selected SAF OutputStream
     * with Bearer authentication — zero storage permissions required.
     */
    suspend fun downloadArtifactZip(
        token: String,
        downloadUrl: String,
        targetStream: OutputStream
    ): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            val auth = requireBearer(token)
            val request = Request.Builder()
                .url(downloadUrl)
                .header("Authorization", auth)
                .get()
                .build()
            okHttp.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Download failed (${resp.code}: ${resp.message})")
                }
                val body = resp.body ?: throw IllegalStateException("Empty artifact response.")
                body.byteStream().use { input ->
                    targetStream.use { out ->
                        input.copyTo(out)
                    }
                }
            }
        }
    }

    companion object {
        const val ANDROID_APK_WORKFLOW_PATH = ".github/workflows/build-apk.yml"

        val ANDROID_APK_WORKFLOW_YAML = """
name: Build Android APK

on:
  push:
    branches: [ "main", "master" ]
  pull_request:
    branches: [ "main", "master" ]
  workflow_dispatch:

jobs:
  build-apk:
    runs-on: ubuntu-latest
    steps:
      - name: Checkout repository
        uses: actions/checkout@v4

      - name: Set up JDK 17
        uses: actions/setup-java@v4
        with:
          java-version: '17'
          distribution: 'temurin'

      - name: Setup Gradle cache
        uses: gradle/actions/setup-gradle@v4

      - name: Make Gradle wrapper executable
        run: chmod +x ./gradlew

      - name: Build Debug APK
        run: ./gradlew assembleDebug --stacktrace

      - name: Upload APK artifact
        uses: actions/upload-artifact@v4
        with:
          name: app-debug-apk
          path: app/build/outputs/apk/debug/*.apk
          retention-days: 14
""".trimIndent()
    }
}
