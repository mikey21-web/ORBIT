package com.orbit.assistant.core.cap.phone

import com.orbit.assistant.core.screen.observation.ObsKind
import com.orbit.assistant.core.screen.observation.Observation
import com.orbit.assistant.core.prompt.Prompts
import com.orbit.assistant.core.tool.ArgError
import com.orbit.assistant.core.tool.Args
import com.orbit.assistant.core.tool.LinkPolicy
import com.orbit.assistant.core.tool.Risk
import com.orbit.assistant.core.tool.ToolContext
import com.orbit.assistant.core.tool.ToolDef
import com.orbit.assistant.core.tool.ToolExecution
import com.orbit.assistant.core.tool.Verb
import com.orbit.assistant.core.tool.str
import com.orbit.assistant.core.screen.uistate.action
import com.orbit.assistant.core.workspace.SandboxPaths
import kotlinx.serialization.json.JsonPrimitive


internal object ShareImage : PhoneTool {
    override val verb = Verb.ShareImage
    override val label = "Share image to app"
    override val risk = Risk.Write
    override val showsScreenAfter = true
    override val logged = true
    override val def = ToolDef("phone_share_image", Prompts.tool("phone_share_image"),
        mapOf(
            "package" to str("Exact package name of the app to share the image to, e.g. com.example.app."),
            "path" to str("Workspace image path, e.g. /workspace/out/images/cat.png or /workspace/inbox/photo.jpg."),
            "text" to str("Optional caption to share with the image, at most 2000 characters."),
        ),
        listOf("package", "path"))

    override fun available(ctx: ToolContext) = ctx.phone.screen.canShareImage
    override fun offered(ctx: ToolContext) = available(ctx)

    override suspend fun execute(a: Args, ctx: ToolContext): ToolExecution {
        val p = a.str("package")!!
        if (!LinkPolicy.PACKAGE.matches(p)) throw ArgError("package", "must be an Android package name")
        val path = a.str("path", max = 500)!!.trim()
        val prefix = SandboxPaths.WORKSPACE + "/"
        if (!path.startsWith(prefix) || path.removePrefix(prefix).split('/').any { it.isEmpty() || it == "." || it == ".." }) {
            throw ArgError("path", "must be a workspace image path under $prefix")
        }
        val text = a.str("text", max = 2000)
        
        ctx.refusedPay = null
        val r = ctx.action(ctx.phone.screen.shareImage(p, path, text))
        if (r.content["ok"] != JsonPrimitive(true)) return r
        ctx.appOpened = true
        return r
    }

    override fun logTarget(o: kotlinx.serialization.json.JsonObject, r: ToolExecution, ctx: ToolContext) =
        (o["package"] as? JsonPrimitive)?.content

    override fun observations(o: kotlinx.serialization.json.JsonObject, r: ToolExecution, log: com.orbit.assistant.core.tool.EvidenceLog): List<Observation> {
        if (r.content["ok"] != JsonPrimitive(true)) return emptyList()
        return listOfNotNull((o["package"] as? JsonPrimitive)?.content?.let { p ->
            Observation(ObsKind.Fact, "$name opened the image share sheet for $p (not sent yet)", source = PHONE)
        })
    }
}
