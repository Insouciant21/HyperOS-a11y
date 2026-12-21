package com.insou.autoa11y.shell

internal fun checkedOutput(exitCode: Int, output: String): String {
    require(exitCode == 0) { "命令失败 ($exitCode) $output" }
    return output
}

internal fun installResult(output: String): String {
    require(output.lineSequence().any { it == "Success" || it.startsWith("Success:") }) {
        output.ifBlank { "安装命令未返回成功状态" }
    }
    return output
}

internal fun updatedServices(current: String, component: String, enable: Boolean): String {
    fun fullName(value: String) = value.replace("/.", "/" + value.substringBefore('/') + ".")
    val target = fullName(component)
    val services = current.split(':').filter { it.isNotBlank() && fullName(it) != target }
    return (if (enable) services + component else services).joinToString(":")
}
