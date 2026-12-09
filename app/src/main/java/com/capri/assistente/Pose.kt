package com.capri.assistente

/**
 * As poses da Capri de corpo inteiro (res/drawable-nodpi/capri_pose_*.webp; os originais ficam em arte/poses).
 * O serviço escolhe a pose conforme o momento da conversa e a janela do assistente a mostra.
 */
enum class Pose(val res: Int) {
    CHEGANDO(R.drawable.capri_pose_1),
    OUVINDO(R.drawable.capri_pose_2),
    PENSANDO(R.drawable.capri_pose_3),
    FALANDO(R.drawable.capri_pose_4),
    OK(R.drawable.capri_pose_5),
    TCHAU(R.drawable.capri_pose_6),
    RINDO(R.drawable.capri_pose_7),
    RAIVA(R.drawable.capri_pose_8),
    CONFUSA(R.drawable.capri_pose_9),
    ERRO(R.drawable.capri_pose_10),
    ANIMADA(R.drawable.capri_pose_11),
    AGENDA(R.drawable.capri_pose_12),
    PESQUISANDO(R.drawable.capri_pose_13),
    LIGANDO(R.drawable.capri_pose_14),
    TIMER(R.drawable.capri_pose_15),
}

/**
 * A IA pode começar a resposta com uma etiqueta de humor ("[rindo] Essa foi boa!"). A etiqueta escolhe a pose
 * e sai do texto antes de ele ser falado ou guardado no histórico.
 */
object Mood {
    val TAGS = mapOf(
        "rindo" to Pose.RINDO,
        "raiva" to Pose.RAIVA,
        "confusa" to Pose.CONFUSA,
        "animada" to Pose.ANIMADA,
        "ok" to Pose.OK,
    )

    private val TAG = Regex("""^\s*\[([^\]]{1,20})]\s*""")

    /** (pose da etiqueta, ou null; texto sem a etiqueta). Etiqueta desconhecida também sai do texto. */
    fun split(text: String): Pair<Pose?, String> {
        val m = TAG.find(text) ?: return null to text
        val pose = TAGS[normalize(m.groupValues[1])]
        return pose to text.substring(m.range.last + 1).trim()
    }
}
