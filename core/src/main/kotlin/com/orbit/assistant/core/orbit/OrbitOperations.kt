package com.orbit.assistant.core.orbit

data class RepoProposal(
    val url: String,
    val license: String,
    val risk: String,
    val summary: String,
)

class OrbitLearn {
    private val proposals = LinkedHashMap<String, RepoProposal>()

    fun inspect(repoUrl: String): RepoProposal {
        val proposal = RepoProposal(
            url = repoUrl,
            license = "unknown",
            risk = "review-required",
            summary = "Static proposal only; no install, no privilege grant, no network execution.",
        )
        proposals[repoUrl] = proposal
        return proposal
    }

    fun proposals(): List<RepoProposal> = proposals.values.toList()
}

data class HealthRecord(val name: String, val healthy: Boolean, val message: String)

class SelfMonitor {
    private val records = LinkedHashMap<String, HealthRecord>()

    fun check(name: String, healthy: Boolean, message: String = "") {
        records[name] = HealthRecord(name, healthy, message)
    }

    fun unhealthy(): List<HealthRecord> = records.values.filter { !it.healthy }

    fun recover(name: String, action: String): HealthRecord? {
        val current = records[name] ?: return null
        val recovered = current.copy(healthy = true, message = "recovered:$action")
        records[name] = recovered
        return recovered
    }
}

class WorkloadScheduler {
    fun choose(offline: Boolean, localAvailable: Boolean, remoteAvailable: Boolean): String = when {
        offline || localAvailable -> "phone"
        remoteAvailable -> "laptop"
        else -> "phone"
    }
}

data class ConsentRecord(val source: String, val allowed: Boolean, val updatedAtMs: Long = System.currentTimeMillis())

class DataOwnership {
    private val consents = LinkedHashMap<String, ConsentRecord>()
    private val audit = mutableListOf<String>()

    fun consent(source: String, allowed: Boolean) {
        consents[source] = ConsentRecord(source, allowed)
        audit += "consent:$source=$allowed"
    }

    fun allowed(source: String): Boolean = consents[source]?.allowed == true

    fun export(): String {
        audit += "export"
        return consents.values.joinToString("\n") { "${it.source}=${it.allowed}" }
    }

    fun delete(source: String) {
        consents.remove(source)
        audit += "delete:$source"
    }

    fun auditLog(): List<String> = audit.toList()
}
