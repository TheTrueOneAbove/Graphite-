package app.ember.launcher.engine

import android.content.Context
import android.content.Intent

/** Shows why the game stopped. Called from the game process (also by native code through `ExitActivity`). */
object GameExit {
  const val EXTRA_CODE = "code"
  const val EXTRA_SIGNAL = "signal"
  const val EXTRA_NOTE = "note"

  @JvmStatic
  fun show(ctx: Context, code: Int, signal: Boolean, note: String?) {
    ctx.startActivity(
      Intent(ctx, GameExitActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        .putExtra(EXTRA_CODE, code).putExtra(EXTRA_SIGNAL, signal).putExtra(EXTRA_NOTE, note),
    )
  }
}
