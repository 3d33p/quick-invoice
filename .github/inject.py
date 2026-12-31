import sys
f=sys.argv[1]+'/app/src/main/java/app/quickinvoice/MainActivity.kt'
t=open(f).read()
a='setContent { AppTheme { QuickInvoiceApp(model, ::open, ::share) } }'
assert a in t
t=t.replace(a,"""setContentView(LosesKeyboardEnd(this).apply {
            addView(androidx.compose.ui.platform.ComposeView(context).apply { setContent { AppTheme { QuickInvoiceApp(model, ::open, ::share) } } })
        })""")
t+="""
@android.annotation.SuppressLint("NewApi", "ViewConstructor")
class LosesKeyboardEnd(context: android.content.Context) : android.widget.FrameLayout(context) {
    private fun closing() = rootWindowInsets?.isVisible(android.view.WindowInsets.Type.ime()) == false
    override fun dispatchWindowInsetsAnimationProgress(i: android.view.WindowInsets, r: MutableList<android.view.WindowInsetsAnimation>) =
        if (closing()) i else super.dispatchWindowInsetsAnimationProgress(i, r)
    override fun dispatchWindowInsetsAnimationEnd(a: android.view.WindowInsetsAnimation) {
        if (!closing()) super.dispatchWindowInsetsAnimationEnd(a)
    }
}
"""
open(f,'w').write(t)
