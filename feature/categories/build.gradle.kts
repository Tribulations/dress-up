plugins {
    alias(libs.plugins.dressup.android.feature)
}

// Managing categories: add, rename, hide, merge, turn into a detail and remove (ARCHITECTURE.md §5).
dependencies {
    implementation(libs.androidx.activity.compose) // BackHandler while selecting
}
