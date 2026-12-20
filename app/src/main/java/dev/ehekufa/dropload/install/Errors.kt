package dev.ehekufa.dropload.install

import java.lang.reflect.InvocationTargetException

internal fun Throwable.readableMessage(): String {
    val root = if (this is InvocationTargetException) (targetException ?: this) else this
    val detail = root.message?.takeIf { it.isNotBlank() } ?: root.javaClass.simpleName
    return when (root) {
        is SecurityException ->
            "Shizuku отклонил вызов: $detail\nПроверьте, что разрешение Shizuku выдано именно DropLoad."
        is NoSuchMethodException ->
            "Не найден системный метод установщика ($detail).\n" +
                "Скорее всего, прошивка изменила PackageInstaller или Shizuku не запущен."
        is ClassNotFoundException ->
            "Скрытый API Android недоступен ($detail).\nПерезапустите приложение после запуска Shizuku."
        is UnsatisfiedLinkError ->
            "Не удалось инициализировать обход ограничений скрытого API: $detail"
        else -> detail
    }
}
