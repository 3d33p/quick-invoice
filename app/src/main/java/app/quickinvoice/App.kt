package app.quickinvoice

import android.app.Application

class App : Application() {
    lateinit var pdfs: PdfFiles
        private set
    lateinit var lock: AppLock
        private set
    lateinit var reminder: Reminder
        private set
    lateinit var store: Store
        private set

    override fun onCreate() {
        super.onCreate()
        pdfs = PdfFiles(this)
        lock = AppLock(this)
        reminder = Reminder(this)
        store = Store(this, pdfs)
    }
}
