package com.example.data.remote

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

@JsonClass(generateAdapter = true)
data class GitHubUser(
    val login: String,
    val name: String? = null,
    @Json(name = "avatar_url") val avatarUrl: String? = null,
    @Json(name = "public_repos") val publicRepos: Int = 0
)

@JsonClass(generateAdapter = true)
data class GitHubRepo(
    val id: Long,
    val name: String,
    @Json(name = "full_name") val fullName: String,
    val private: Boolean = false,
    val description: String? = null,
    val language: String? = null,
    @Json(name = "default_branch") val defaultBranch: String = "main",
    @Json(name = "stargazers_count") val stars: Int = 0,
    @Json(name = "open_issues_count") val openIssues: Int = 0,
    @Json(name = "updated_at") val updatedAt: String? = null
)

@JsonClass(generateAdapter = true)
data class GitHubBranch(
    val name: String,
    val commit: GitHubBranchCommit
)

@JsonClass(generateAdapter = true)
data class GitHubBranchCommit(
    val sha: String
)

@JsonClass(generateAdapter = true)
data class GitHubContentItem(
    val name: String,
    val path: String,
    val sha: String,
    val size: Long = 0L,
    val type: String, // "file", "dir"
    val content: String? = null,
    val encoding: String? = null,
    @Json(name = "html_url") val htmlUrl: String? = null
)

@JsonClass(generateAdapter = true)
data class GitHubRefResponse(
    val ref: String,
    @Json(name = "object") val refObject: GitHubRefObject
)

@JsonClass(generateAdapter = true)
data class GitHubRefObject(
    val sha: String,
    val type: String? = null
)

@JsonClass(generateAdapter = true)
data class CreateRefRequest(
    val ref: String,
    val sha: String
)

@JsonClass(generateAdapter = true)
data class PutContentRequest(
    val message: String,
    val content: String, // Base64 encoded
    val branch: String,
    val sha: String? = null
)

@JsonClass(generateAdapter = true)
data class PutContentResponse(
    val content: GitHubContentItem? = null,
    val commit: GitHubCommitInfo? = null
)

@JsonClass(generateAdapter = true)
data class GitHubCommitInfo(
    val sha: String,
    val message: String? = null,
    @Json(name = "html_url") val htmlUrl: String? = null
)

@JsonClass(generateAdapter = true)
data class CreatePullRequestBody(
    val title: String,
    val body: String,
    val head: String,
    val base: String
)

@JsonClass(generateAdapter = true)
data class GitHubPullRequest(
    val id: Long,
    val number: Int,
    val title: String,
    val state: String,
    val body: String? = null,
    @Json(name = "html_url") val htmlUrl: String? = null,
    val user: GitHubUser? = null,
    val head: GitHubPrBranch,
    val base: GitHubPrBranch,
    val draft: Boolean = false,
    val mergeable: Boolean? = null,
    @Json(name = "changed_files") val changedFiles: Int? = null,
    val additions: Int? = null,
    val deletions: Int? = null,
    @Json(name = "updated_at") val updatedAt: String? = null
)

@JsonClass(generateAdapter = true)
data class GitHubPrBranch(
    val ref: String,
    val sha: String
)

@JsonClass(generateAdapter = true)
data class GitHubPrFile(
    val filename: String,
    val status: String,
    val additions: Int = 0,
    val deletions: Int = 0,
    val patch: String? = null
)

@JsonClass(generateAdapter = true)
data class CreateReviewRequest(
    val body: String,
    val event: String // "APPROVE", "REQUEST_CHANGES", "COMMENT"
)

@JsonClass(generateAdapter = true)
data class ReviewResponse(
    val id: Long,
    val state: String,
    val body: String? = null
)

@JsonClass(generateAdapter = true)
data class MergePullRequestBody(
    @Json(name = "commit_title") val commitTitle: String? = null,
    @Json(name = "merge_method") val mergeMethod: String = "squash"
)

@JsonClass(generateAdapter = true)
data class MergePullResponse(
    val sha: String? = null,
    val merged: Boolean = false,
    val message: String? = null
)

@JsonClass(generateAdapter = true)
data class WorkflowsResponse(
    @Json(name = "total_count") val totalCount: Int = 0,
    val workflows: List<GitHubWorkflow> = emptyList()
)

@JsonClass(generateAdapter = true)
data class GitHubWorkflow(
    val id: Long,
    val name: String,
    val path: String,
    val state: String
)

@JsonClass(generateAdapter = true)
data class DispatchWorkflowBody(
    val ref: String
)

@JsonClass(generateAdapter = true)
data class WorkflowRunsResponse(
    @Json(name = "total_count") val totalCount: Int = 0,
    @Json(name = "workflow_runs") val workflowRuns: List<GitHubWorkflowRun> = emptyList()
)

@JsonClass(generateAdapter = true)
data class GitHubWorkflowRun(
    val id: Long,
    val name: String? = null,
    @Json(name = "run_number") val runNumber: Int = 0,
    val status: String, // queued, in_progress, completed
    val conclusion: String? = null, // success, failure, cancelled, etc.
    @Json(name = "head_branch") val headBranch: String = "",
    @Json(name = "head_sha") val headSha: String = "",
    @Json(name = "html_url") val htmlUrl: String? = null,
    @Json(name = "display_title") val displayTitle: String? = null,
    @Json(name = "created_at") val createdAt: String? = null,
    @Json(name = "updated_at") val updatedAt: String? = null
)

@JsonClass(generateAdapter = true)
data class ArtifactsResponse(
    @Json(name = "total_count") val totalCount: Int = 0,
    val artifacts: List<GitHubArtifact> = emptyList()
)

@JsonClass(generateAdapter = true)
data class GitHubArtifact(
    val id: Long,
    val name: String,
    @Json(name = "size_in_bytes") val sizeInBytes: Long = 0L,
    val expired: Boolean = false,
    @Json(name = "archive_download_url") val archiveDownloadUrl: String? = null,
    @Json(name = "created_at") val createdAt: String? = null
)

@JsonClass(generateAdapter = true)
data class JobsResponse(
    @Json(name = "total_count") val totalCount: Int = 0,
    val jobs: List<GitHubJob> = emptyList()
)

@JsonClass(generateAdapter = true)
data class GitHubJob(
    val id: Long,
    val name: String,
    val status: String,
    val conclusion: String? = null,
    val steps: List<GitHubJobStep> = emptyList()
)

@JsonClass(generateAdapter = true)
data class GitHubJobStep(
    val name: String,
    val status: String,
    val conclusion: String? = null,
    val number: Int = 0
)

@JsonClass(generateAdapter = true)
data class GitHubIssue(
    val id: Long,
    val number: Int,
    val title: String,
    val state: String,
    val body: String? = null,
    @Json(name = "html_url") val htmlUrl: String? = null,
    val user: GitHubUser? = null,
    @Json(name = "pull_request") val pullRequest: Map<String, Any>? = null,
    val labels: List<GitHubLabel> = emptyList(),
    @Json(name = "comments") val commentsCount: Int = 0,
    @Json(name = "updated_at") val updatedAt: String? = null
)

@JsonClass(generateAdapter = true)
data class GitHubLabel(
    val name: String,
    val color: String? = null
)

@JsonClass(generateAdapter = true)
data class CreateIssueRequest(
    val title: String,
    val body: String
)

@JsonClass(generateAdapter = true)
data class PatchIssueRequest(
    val state: String
)

@JsonClass(generateAdapter = true)
data class GitHubRelease(
    val id: Long,
    @Json(name = "tag_name") val tagName: String,
    val name: String? = null,
    val body: String? = null,
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    @Json(name = "html_url") val htmlUrl: String? = null,
    @Json(name = "published_at") val publishedAt: String? = null,
    val assets: List<GitHubReleaseAsset> = emptyList()
)

@JsonClass(generateAdapter = true)
data class GitHubReleaseAsset(
    val id: Long,
    val name: String,
    val size: Long = 0L,
    @Json(name = "download_count") val downloadCount: Int = 0,
    @Json(name = "browser_download_url") val browserDownloadUrl: String? = null,
    @Json(name = "content_type") val contentType: String? = null
)

@JsonClass(generateAdapter = true)
data class CreateReleaseRequest(
    @Json(name = "tag_name") val tagName: String,
    val name: String,
    val body: String,
    val prerelease: Boolean = false
)

interface GitHubApi {
    @GET("user")
    suspend fun getAuthenticatedUser(
        @Header("Authorization") auth: String
    ): Response<GitHubUser>

    @GET("user/repos")
    suspend fun listUserRepos(
        @Header("Authorization") auth: String,
        @Query("sort") sort: String = "updated",
        @Query("per_page") perPage: Int = 40
    ): Response<List<GitHubRepo>>

    @GET("repos/{owner}/{repo}")
    suspend fun getRepo(
        @Header("Authorization") auth: String?,
        @Path("owner") owner: String,
        @Path("repo") repo: String
    ): Response<GitHubRepo>

    @GET("repos/{owner}/{repo}/branches")
    suspend fun listBranches(
        @Header("Authorization") auth: String?,
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Query("per_page") perPage: Int = 30
    ): Response<List<GitHubBranch>>

    @GET("repos/{owner}/{repo}/contents/{path}")
    suspend fun getContentsList(
        @Header("Authorization") auth: String?,
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path(value = "path", encoded = true) path: String,
        @Query("ref") ref: String
    ): Response<List<GitHubContentItem>>

    @GET("repos/{owner}/{repo}/contents/{path}")
    suspend fun getFileContent(
        @Header("Authorization") auth: String?,
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path(value = "path", encoded = true) path: String,
        @Query("ref") ref: String
    ): Response<GitHubContentItem>

    @GET("repos/{owner}/{repo}/git/ref/heads/{branch}")
    suspend fun getBranchRef(
        @Header("Authorization") auth: String,
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path(value = "branch", encoded = true) branch: String
    ): Response<GitHubRefResponse>

    @POST("repos/{owner}/{repo}/git/refs")
    suspend fun createRef(
        @Header("Authorization") auth: String,
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Body body: CreateRefRequest
    ): Response<GitHubRefResponse>

    @PUT("repos/{owner}/{repo}/contents/{path}")
    suspend fun putFileContent(
        @Header("Authorization") auth: String,
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path(value = "path", encoded = true) path: String,
        @Body body: PutContentRequest
    ): Response<PutContentResponse>

    @GET("repos/{owner}/{repo}/pulls")
    suspend fun listPullRequests(
        @Header("Authorization") auth: String?,
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Query("state") state: String = "open",
        @Query("per_page") perPage: Int = 25
    ): Response<List<GitHubPullRequest>>

    @POST("repos/{owner}/{repo}/pulls")
    suspend fun createPullRequest(
        @Header("Authorization") auth: String,
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Body body: CreatePullRequestBody
    ): Response<GitHubPullRequest>

    @GET("repos/{owner}/{repo}/pulls/{pullNumber}/files")
    suspend fun listPullFiles(
        @Header("Authorization") auth: String?,
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path("pullNumber") pullNumber: Int
    ): Response<List<GitHubPrFile>>

    @POST("repos/{owner}/{repo}/pulls/{pullNumber}/reviews")
    suspend fun createReview(
        @Header("Authorization") auth: String,
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path("pullNumber") pullNumber: Int,
        @Body body: CreateReviewRequest
    ): Response<ReviewResponse>

    @PUT("repos/{owner}/{repo}/pulls/{pullNumber}/merge")
    suspend fun mergePullRequest(
        @Header("Authorization") auth: String,
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path("pullNumber") pullNumber: Int,
        @Body body: MergePullRequestBody
    ): Response<MergePullResponse>

    @GET("repos/{owner}/{repo}/actions/workflows")
    suspend fun listWorkflows(
        @Header("Authorization") auth: String?,
        @Path("owner") owner: String,
        @Path("repo") repo: String
    ): Response<WorkflowsResponse>

    @POST("repos/{owner}/{repo}/actions/workflows/{workflowId}/dispatches")
    suspend fun dispatchWorkflow(
        @Header("Authorization") auth: String,
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path("workflowId") workflowId: Long,
        @Body body: DispatchWorkflowBody
    ): Response<Unit>

    @GET("repos/{owner}/{repo}/actions/runs")
    suspend fun listWorkflowRuns(
        @Header("Authorization") auth: String?,
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Query("per_page") perPage: Int = 20
    ): Response<WorkflowRunsResponse>

    @GET("repos/{owner}/{repo}/actions/runs/{runId}/artifacts")
    suspend fun listRunArtifacts(
        @Header("Authorization") auth: String?,
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path("runId") runId: Long
    ): Response<ArtifactsResponse>

    @GET("repos/{owner}/{repo}/actions/runs/{runId}/jobs")
    suspend fun listRunJobs(
        @Header("Authorization") auth: String?,
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path("runId") runId: Long
    ): Response<JobsResponse>

    @GET("repos/{owner}/{repo}/issues")
    suspend fun listIssues(
        @Header("Authorization") auth: String?,
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Query("state") state: String = "all",
        @Query("per_page") perPage: Int = 30
    ): Response<List<GitHubIssue>>

    @POST("repos/{owner}/{repo}/issues")
    suspend fun createIssue(
        @Header("Authorization") auth: String,
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Body body: CreateIssueRequest
    ): Response<GitHubIssue>

    @PATCH("repos/{owner}/{repo}/issues/{issueNumber}")
    suspend fun patchIssue(
        @Header("Authorization") auth: String,
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path("issueNumber") issueNumber: Int,
        @Body body: PatchIssueRequest
    ): Response<GitHubIssue>

    @GET("repos/{owner}/{repo}/releases")
    suspend fun listReleases(
        @Header("Authorization") auth: String?,
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Query("per_page") perPage: Int = 20
    ): Response<List<GitHubRelease>>

    @POST("repos/{owner}/{repo}/releases")
    suspend fun createRelease(
        @Header("Authorization") auth: String,
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Body body: CreateReleaseRequest
    ): Response<GitHubRelease>
}
