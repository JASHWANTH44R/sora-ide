use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct TemplateSpec {
    pub id: String,
    pub name: String,
    pub description: String,
    pub kotlin_only: bool,
    pub min_sdk_floor: u32,
    pub coming_soon: bool,
    pub category: String, // "android" or "multiplatform"
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct TemplateRequest {
    pub app_name: String,
    pub package_name: String,
    pub template_id: String,
    pub language: String,
    pub min_sdk: u32,
    pub target_sdk: u32,
    pub build_script: String, // "kts" or "groovy"
}

pub fn templates_catalog() -> Vec<TemplateSpec> {
    vec![
        TemplateSpec { id: "no_activity".into(), name: "No Activity".into(), description: "Empty Android app module with manifest, theme, and Gradle setup.".into(), kotlin_only: false, min_sdk_floor: 24, coming_soon: false, category: "android".into() },
        TemplateSpec { id: "empty_views".into(), name: "Empty Views".into(), description: "Single Activity with ConstraintLayout and Edge-to-Edge XML views.".into(), kotlin_only: false, min_sdk_floor: 24, coming_soon: false, category: "android".into() },
        TemplateSpec { id: "basic_views".into(), name: "Basic Views".into(), description: "Toolbar, CoordinatorLayout, FAB with Snackbar, and two-fragment toggle.".into(), kotlin_only: false, min_sdk_floor: 24, coming_soon: false, category: "android".into() },
        TemplateSpec { id: "bottom_nav".into(), name: "Bottom Navigation".into(), description: "Material BottomNavigationView switching Home, Dashboard, and Alerts tabs.".into(), kotlin_only: false, min_sdk_floor: 24, coming_soon: false, category: "android".into() },
        TemplateSpec { id: "nav_drawer".into(), name: "Navigation Drawer".into(), description: "DrawerLayout and NavigationView sidebar with Home, Gallery, and Tools views.".into(), kotlin_only: false, min_sdk_floor: 24, coming_soon: false, category: "android".into() },
        TemplateSpec { id: "responsive_views".into(), name: "Responsive Views".into(), description: "Phone single-pane and tablet sw600dp two-pane master-detail layouts.".into(), kotlin_only: false, min_sdk_floor: 24, coming_soon: false, category: "android".into() },
        TemplateSpec { id: "compose".into(), name: "Compose".into(), description: "Jetpack Compose Material 3 starter with Scaffold, counter, and @Preview.".into(), kotlin_only: true, min_sdk_floor: 24, coming_soon: false, category: "android".into() },
        TemplateSpec { id: "native_cpp".into(), name: "Native C++".into(), description: "Android app linked to a CMake C++ library over JNI.".into(), kotlin_only: false, min_sdk_floor: 24, coming_soon: false, category: "android".into() },
        TemplateSpec { id: "game_activity".into(), name: "Game Activity".into(), description: "Full-screen OpenGL ES 2 native game loop (requires minSdk 30+).".into(), kotlin_only: false, min_sdk_floor: 30, coming_soon: false, category: "android".into() },
        // Explicit Section 5.3 exception
        TemplateSpec { id: "flutter".into(), name: "Flutter".into(), description: "Cross-platform Flutter app template.".into(), kotlin_only: false, min_sdk_floor: 24, coming_soon: true, category: "multiplatform".into() },
        TemplateSpec { id: "react_native".into(), name: "React Native".into(), description: "React Native mobile app template.".into(), kotlin_only: false, min_sdk_floor: 24, coming_soon: true, category: "multiplatform".into() },
        TemplateSpec { id: "next_js".into(), name: "Next.js".into(), description: "Next.js web app template.".into(), kotlin_only: false, min_sdk_floor: 24, coming_soon: true, category: "multiplatform".into() },
    ]
}

fn xml_escape(s: &str) -> String {
    s.replace('&', "&amp;").replace('<', "&lt;").replace('>', "&gt;").replace('"', "&quot;")
}

fn jni_mangle(pkg: &str) -> String {
    pkg.replace('_', "_1").replace('.', "_")
}

pub fn generate_template_files(req: &TemplateRequest) -> Result<Vec<(String, String)>, String> {
    let valid_ids = [
        "no_activity", "empty_views", "basic_views", "bottom_nav", "nav_drawer",
        "responsive_views", "compose", "native_cpp", "game_activity",
    ];
    if !valid_ids.contains(&req.template_id.as_str()) {
        return Err(format!("Template '{}' is unavailable.", req.template_id));
    }
    let is_kt = req.language == "kotlin";
    let is_kts = req.build_script == "kts";
    let is_compose = req.template_id == "compose";
    let is_cpp = req.template_id == "native_cpp" || req.template_id == "game_activity";
    let pkg = &req.package_name;
    let pkg_dir = format!("app/src/main/java/{}", pkg.replace('.', "/"));
    let app_name_xml = xml_escape(&req.app_name);
    let mut files: Vec<(String, String)> = Vec::new();

    // settings.gradle(.kts)
    if is_kts {
        files.push(("settings.gradle.kts".into(), format!(
            "pluginManagement {{ repositories {{ google(); mavenCentral(); gradlePluginPortal() }} }}\ndependencyResolutionManagement {{ repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS); repositories {{ google(); mavenCentral() }} }}\nrootProject.name = \"{}\"\ninclude(\":app\")\n",
            req.app_name
        )));
        files.push(("build.gradle.kts".into(), format!(
            "plugins {{\n    id(\"com.android.application\") version \"8.11.1\" apply false\n{}    id(\"org.jetbrains.kotlin.plugin.compose\") version \"2.1.20\" apply false\n}}\n",
            if is_kt || is_compose { "    id(\"org.jetbrains.kotlin.android\") version \"2.1.20\" apply false\n" } else { "" }
        )));
    } else {
        files.push(("settings.gradle".into(), format!(
            "pluginManagement {{ repositories {{ google(); mavenCentral(); gradlePluginPortal() }} }}\ndependencyResolutionManagement {{ repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS); repositories {{ google(); mavenCentral() }} }}\nrootProject.name = \"{}\"\ninclude ':app'\n",
            req.app_name
        )));
        files.push(("build.gradle".into(), format!(
            "plugins {{\n    id 'com.android.application' version '8.11.1' apply false\n{}    id 'org.jetbrains.kotlin.plugin.compose' version '2.1.20' apply false\n}}\n",
            if is_kt || is_compose { "    id 'org.jetbrains.kotlin.android' version '2.1.20' apply false\n" } else { "" }
        )));
    }

    // Remove unused compose plugin line when not Compose
    if !is_compose {
        if let Some((_, root_g)) = files.get_mut(1) {
            *root_g = root_g
                .lines()
                .filter(|l| !l.contains("kotlin.plugin.compose"))
                .collect::<Vec<_>>()
                .join("\n")
                + "\n";
        }
    }

    files.push(("gradle.properties".into(), "android.useAndroidX=true\nandroid.nonTransitiveRClass=true\norg.gradle.jvmargs=-Xmx1536m\n".into()));

    // app/build.gradle(.kts)
    files.push((
        if is_kts { "app/build.gradle.kts" } else { "app/build.gradle" }.into(),
        build_app_gradle(req, is_kt, is_kts, is_compose, is_cpp),
    ));

    // Shared resources
    files.push(("app/src/main/res/values/strings.xml".into(), format!(
        "<resources>\n    <string name=\"app_name\">{}</string>\n    <string name=\"hello_world\">Hello from sora.ide!</string>\n    <string name=\"action_next\">Next screen</string>\n    <string name=\"action_prev\">Back</string>\n    <string name=\"nav_home\">Home</string>\n    <string name=\"nav_dashboard\">Dashboard</string>\n    <string name=\"nav_notifications\">Alerts</string>\n    <string name=\"nav_gallery\">Gallery</string>\n    <string name=\"nav_tools\">Tools</string>\n    <string name=\"pane_detail_hint\">Select an item to view details.</string>\n</resources>\n",
        app_name_xml
    )));
    files.push(("app/src/main/res/values/colors.xml".into(), "<resources>\n    <color name=\"brand_primary\">#2B5FB8</color>\n    <color name=\"brand_surface\">#F6F8FC</color>\n</resources>\n".into()));
    files.push(("app/src/main/res/values/themes.xml".into(), if is_compose {
        "<resources>\n    <style name=\"Theme.SoraApp\" parent=\"android:Theme.Material.Light.NoActionBar\"/>\n</resources>\n".to_string()
    } else {
        "<resources>\n    <style name=\"Theme.SoraApp\" parent=\"Theme.Material3.DayNight.NoActionBar\">\n        <item name=\"colorPrimary\">@color/brand_primary</item>\n    </style>\n</resources>\n".to_string()
    }));
    files.push(("app/src/main/res/drawable/ic_launcher_foreground.xml".into(), "<vector xmlns:android=\"http://schemas.android.com/apk/res/android\" android:width=\"108dp\" android:height=\"108dp\" android:viewportWidth=\"108\" android:viewportHeight=\"108\"><path android:fillColor=\"#FFFFFF\" android:pathData=\"M32,36 L52,54 L32,72 L38,78 L64,54 L38,30 Z M58,72 L78,72 L78,64 L58,64 Z\"/></vector>\n".into()));
    files.push(("app/src/main/res/values/ic_launcher_background.xml".into(), "<resources><color name=\"ic_launcher_background\">#2B5FB8</color></resources>\n".into()));
    files.push(("app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml".into(), "<adaptive-icon xmlns:android=\"http://schemas.android.com/apk/res/android\"><background android:drawable=\"@color/ic_launcher_background\"/><foreground android:drawable=\"@drawable/ic_launcher_foreground\"/></adaptive-icon>\n".into()));

    // AndroidManifest.xml
    let manifest_activity = if req.template_id == "no_activity" {
        String::new()
    } else {
        "        <activity android:name=\".MainActivity\" android:exported=\"true\">\n            <intent-filter>\n                <action android:name=\"android.intent.action.MAIN\"/>\n                <category android:name=\"android.intent.category.LAUNCHER\"/>\n            </intent-filter>\n        </activity>\n".to_string()
    };
    files.push(("app/src/main/AndroidManifest.xml".into(), format!(
        "<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\">\n    <application\n        android:allowBackup=\"true\"\n        android:icon=\"@mipmap/ic_launcher\"\n        android:label=\"@string/app_name\"\n        android:theme=\"@style/Theme.SoraApp\">\n{}    </application>\n</manifest>\n",
        manifest_activity
    )));

    // Template-specific files
    match req.template_id.as_str() {
        "no_activity" => {
            files.push(("README.md".into(), format!("# {}\n\nGenerated by sora.ide (No Activity template).\n", req.app_name)));
        }
        "empty_views" => {
            files.push(("app/src/main/res/layout/activity_main.xml".into(), "<androidx.constraintlayout.widget.ConstraintLayout xmlns:android=\"http://schemas.android.com/apk/res/android\" xmlns:app=\"http://schemas.android.com/apk/res-auto\" android:id=\"@+id/main\" android:layout_width=\"match_parent\" android:layout_height=\"match_parent\">\n    <TextView android:id=\"@+id/greeting\" android:layout_width=\"wrap_content\" android:layout_height=\"wrap_content\" android:text=\"@string/hello_world\" android:textSize=\"20sp\" app:layout_constraintBottom_toBottomOf=\"parent\" app:layout_constraintEnd_toEndOf=\"parent\" app:layout_constraintStart_toStartOf=\"parent\" app:layout_constraintTop_toTopOf=\"parent\"/>\n</androidx.constraintlayout.widget.ConstraintLayout>\n".into()));
            if is_kt {
                files.push((format!("{}/MainActivity.kt", pkg_dir), format!(
                    "package {}\n\nimport android.os.Bundle\nimport androidx.appcompat.app.AppCompatActivity\n\nclass MainActivity : AppCompatActivity() {{\n    override fun onCreate(savedInstanceState: Bundle?) {{\n        super.onCreate(savedInstanceState)\n        setContentView(R.layout.activity_main)\n    }}\n}}\n",
                    pkg
                )));
            } else {
                files.push((format!("{}/MainActivity.java", pkg_dir), format!(
                    "package {};\n\nimport android.os.Bundle;\nimport androidx.appcompat.app.AppCompatActivity;\n\npublic class MainActivity extends AppCompatActivity {{\n    @Override\n    protected void onCreate(Bundle savedInstanceState) {{\n        super.onCreate(savedInstanceState);\n        setContentView(R.layout.activity_main);\n    }}\n}}\n",
                    pkg
                )));
            }
        }
        "basic_views" => {
            files.push(("app/src/main/res/layout/activity_main.xml".into(), "<androidx.coordinatorlayout.widget.CoordinatorLayout xmlns:android=\"http://schemas.android.com/apk/res/android\" xmlns:app=\"http://schemas.android.com/apk/res-auto\" android:layout_width=\"match_parent\" android:layout_height=\"match_parent\">\n    <LinearLayout android:layout_width=\"match_parent\" android:layout_height=\"match_parent\" android:orientation=\"vertical\">\n        <com.google.android.material.appbar.MaterialToolbar android:id=\"@+id/toolbar\" android:layout_width=\"match_parent\" android:layout_height=\"?attr/actionBarSize\" app:title=\"@string/app_name\"/>\n        <LinearLayout android:layout_width=\"match_parent\" android:layout_height=\"0dp\" android:layout_weight=\"1\" android:gravity=\"center\" android:orientation=\"vertical\" android:padding=\"24dp\">\n            <TextView android:id=\"@+id/label\" android:layout_width=\"wrap_content\" android:layout_height=\"wrap_content\" android:text=\"@string/hello_world\" android:textSize=\"20sp\"/>\n            <Button android:id=\"@+id/toggle_btn\" android:layout_width=\"wrap_content\" android:layout_height=\"wrap_content\" android:layout_marginTop=\"16dp\" android:text=\"@string/action_next\"/>\n        </LinearLayout>\n    </LinearLayout>\n    <com.google.android.material.floatingactionbutton.FloatingActionButton android:id=\"@+id/fab\" android:layout_width=\"wrap_content\" android:layout_height=\"wrap_content\" android:layout_gravity=\"bottom|end\" android:layout_margin=\"20dp\" android:contentDescription=\"@string/app_name\" app:srcCompat=\"@android:drawable/ic_input_add\"/>\n</androidx.coordinatorlayout.widget.CoordinatorLayout>\n".into()));
            if is_kt {
                files.push((format!("{}/MainActivity.kt", pkg_dir), format!(
                    "package {}\n\nimport android.os.Bundle\nimport android.widget.Button\nimport android.widget.TextView\nimport androidx.appcompat.app.AppCompatActivity\nimport com.google.android.material.floatingactionbutton.FloatingActionButton\nimport com.google.android.material.snackbar.Snackbar\n\nclass MainActivity : AppCompatActivity() {{\n    private var step = 1\n    override fun onCreate(savedInstanceState: Bundle?) {{\n        super.onCreate(savedInstanceState)\n        setContentView(R.layout.activity_main)\n        val label = findViewById<TextView>(R.id.label)\n        val toggle = findViewById<Button>(R.id.toggle_btn)\n        toggle.setOnClickListener {{\n            step = if (step == 1) 2 else 1\n            label.text = \"View $step\"\n            toggle.setText(if (step == 1) R.string.action_next else R.string.action_prev)\n        }}\n        findViewById<FloatingActionButton>(R.id.fab).setOnClickListener {{ v ->\n            Snackbar.make(v, R.string.hello_world, Snackbar.LENGTH_SHORT).show()\n        }}\n    }}\n}}\n",
                    pkg
                )));
            } else {
                files.push((format!("{}/MainActivity.java", pkg_dir), format!(
                    "package {};\n\nimport android.os.Bundle;\nimport android.widget.Button;\nimport android.widget.TextView;\nimport androidx.appcompat.app.AppCompatActivity;\nimport com.google.android.material.floatingactionbutton.FloatingActionButton;\nimport com.google.android.material.snackbar.Snackbar;\n\npublic class MainActivity extends AppCompatActivity {{\n    private int step = 1;\n    @Override\n    protected void onCreate(Bundle savedInstanceState) {{\n        super.onCreate(savedInstanceState);\n        setContentView(R.layout.activity_main);\n        TextView label = findViewById(R.id.label);\n        Button toggle = findViewById(R.id.toggle_btn);\n        toggle.setOnClickListener(v -> {{\n            step = (step == 1) ? 2 : 1;\n            label.setText(\"View \" + step);\n            toggle.setText(step == 1 ? R.string.action_next : R.string.action_prev);\n        }});\n        FloatingActionButton fab = findViewById(R.id.fab);\n        fab.setOnClickListener(v -> Snackbar.make(v, R.string.hello_world, Snackbar.LENGTH_SHORT).show());\n    }}\n}}\n",
                    pkg
                )));
            }
        }
        "bottom_nav" => {
            files.push(("app/src/main/res/menu/bottom_nav_menu.xml".into(), "<menu xmlns:android=\"http://schemas.android.com/apk/res/android\">\n    <item android:id=\"@+id/nav_home\" android:icon=\"@android:drawable/ic_menu_compass\" android:title=\"@string/nav_home\"/>\n    <item android:id=\"@+id/nav_dashboard\" android:icon=\"@android:drawable/ic_menu_agenda\" android:title=\"@string/nav_dashboard\"/>\n    <item android:id=\"@+id/nav_notifications\" android:icon=\"@android:drawable/ic_menu_info_details\" android:title=\"@string/nav_notifications\"/>\n</menu>\n".into()));
            files.push(("app/src/main/res/layout/activity_main.xml".into(), "<LinearLayout xmlns:android=\"http://schemas.android.com/apk/res/android\" xmlns:app=\"http://schemas.android.com/apk/res-auto\" android:layout_width=\"match_parent\" android:layout_height=\"match_parent\" android:orientation=\"vertical\">\n    <FrameLayout android:layout_width=\"match_parent\" android:layout_height=\"0dp\" android:layout_weight=\"1\">\n        <TextView android:id=\"@+id/content_label\" android:layout_width=\"wrap_content\" android:layout_height=\"wrap_content\" android:layout_gravity=\"center\" android:text=\"@string/nav_home\" android:textSize=\"22sp\"/>\n    </FrameLayout>\n    <com.google.android.material.bottomnavigation.BottomNavigationView android:id=\"@+id/bottom_nav\" android:layout_width=\"match_parent\" android:layout_height=\"wrap_content\" app:menu=\"@menu/bottom_nav_menu\"/>\n</LinearLayout>\n".into()));
            if is_kt {
                files.push((format!("{}/MainActivity.kt", pkg_dir), format!(
                    "package {}\n\nimport android.os.Bundle\nimport android.widget.TextView\nimport androidx.appcompat.app.AppCompatActivity\nimport com.google.android.material.bottomnavigation.BottomNavigationView\n\nclass MainActivity : AppCompatActivity() {{\n    override fun onCreate(savedInstanceState: Bundle?) {{\n        super.onCreate(savedInstanceState)\n        setContentView(R.layout.activity_main)\n        val content = findViewById<TextView>(R.id.content_label)\n        findViewById<BottomNavigationView>(R.id.bottom_nav).setOnItemSelectedListener {{ item ->\n            content.text = item.title\n            true\n        }}\n    }}\n}}\n",
                    pkg
                )));
            } else {
                files.push((format!("{}/MainActivity.java", pkg_dir), format!(
                    "package {};\n\nimport android.os.Bundle;\nimport android.widget.TextView;\nimport androidx.appcompat.app.AppCompatActivity;\nimport com.google.android.material.bottomnavigation.BottomNavigationView;\n\npublic class MainActivity extends AppCompatActivity {{\n    @Override\n    protected void onCreate(Bundle savedInstanceState) {{\n        super.onCreate(savedInstanceState);\n        setContentView(R.layout.activity_main);\n        TextView content = findViewById(R.id.content_label);\n        BottomNavigationView nav = findViewById(R.id.bottom_nav);\n        nav.setOnItemSelectedListener(item -> {{\n            content.setText(item.getTitle());\n            return true;\n        }});\n    }}\n}}\n",
                    pkg
                )));
            }
        }
        "nav_drawer" => {
            files.push(("app/src/main/res/menu/drawer_menu.xml".into(), "<menu xmlns:android=\"http://schemas.android.com/apk/res/android\">\n    <item android:id=\"@+id/drawer_home\" android:title=\"@string/nav_home\"/>\n    <item android:id=\"@+id/drawer_gallery\" android:title=\"@string/nav_gallery\"/>\n    <item android:id=\"@+id/drawer_tools\" android:title=\"@string/nav_tools\"/>\n</menu>\n".into()));
            files.push(("app/src/main/res/layout/activity_main.xml".into(), "<androidx.drawerlayout.widget.DrawerLayout xmlns:android=\"http://schemas.android.com/apk/res/android\" xmlns:app=\"http://schemas.android.com/apk/res-auto\" android:id=\"@+id/drawer_layout\" android:layout_width=\"match_parent\" android:layout_height=\"match_parent\">\n    <LinearLayout android:layout_width=\"match_parent\" android:layout_height=\"match_parent\" android:orientation=\"vertical\">\n        <com.google.android.material.appbar.MaterialToolbar android:id=\"@+id/toolbar\" android:layout_width=\"match_parent\" android:layout_height=\"?attr/actionBarSize\" app:title=\"@string/app_name\" app:navigationIcon=\"@android:drawable/ic_menu_sort_by_size\"/>\n        <TextView android:id=\"@+id/drawer_label\" android:layout_width=\"match_parent\" android:layout_height=\"match_parent\" android:gravity=\"center\" android:text=\"@string/nav_home\" android:textSize=\"22sp\"/>\n    </LinearLayout>\n    <com.google.android.material.navigation.NavigationView android:id=\"@+id/nav_view\" android:layout_width=\"wrap_content\" android:layout_height=\"match_parent\" android:layout_gravity=\"start\" app:menu=\"@menu/drawer_menu\"/>\n</androidx.drawerlayout.widget.DrawerLayout>\n".into()));
            if is_kt {
                files.push((format!("{}/MainActivity.kt", pkg_dir), format!(
                    "package {}\n\nimport android.os.Bundle\nimport android.widget.TextView\nimport androidx.appcompat.app.AppCompatActivity\nimport androidx.core.view.GravityCompat\nimport androidx.drawerlayout.widget.DrawerLayout\nimport com.google.android.material.appbar.MaterialToolbar\nimport com.google.android.material.navigation.NavigationView\n\nclass MainActivity : AppCompatActivity() {{\n    override fun onCreate(savedInstanceState: Bundle?) {{\n        super.onCreate(savedInstanceState)\n        setContentView(R.layout.activity_main)\n        val drawer = findViewById<DrawerLayout>(R.id.drawer_layout)\n        val label = findViewById<TextView>(R.id.drawer_label)\n        findViewById<MaterialToolbar>(R.id.toolbar).setNavigationOnClickListener {{ drawer.openDrawer(GravityCompat.START) }}\n        findViewById<NavigationView>(R.id.nav_view).setNavigationItemSelectedListener {{ item ->\n            label.text = item.title\n            drawer.closeDrawer(GravityCompat.START)\n            true\n        }}\n    }}\n}}\n",
                    pkg
                )));
            } else {
                files.push((format!("{}/MainActivity.java", pkg_dir), format!(
                    "package {};\n\nimport android.os.Bundle;\nimport android.widget.TextView;\nimport androidx.appcompat.app.AppCompatActivity;\nimport androidx.core.view.GravityCompat;\nimport androidx.drawerlayout.widget.DrawerLayout;\nimport com.google.android.material.appbar.MaterialToolbar;\nimport com.google.android.material.navigation.NavigationView;\n\npublic class MainActivity extends AppCompatActivity {{\n    @Override\n    protected void onCreate(Bundle savedInstanceState) {{\n        super.onCreate(savedInstanceState);\n        setContentView(R.layout.activity_main);\n        DrawerLayout drawer = findViewById(R.id.drawer_layout);\n        TextView label = findViewById(R.id.drawer_label);\n        MaterialToolbar toolbar = findViewById(R.id.toolbar);\n        toolbar.setNavigationOnClickListener(v -> drawer.openDrawer(GravityCompat.START));\n        NavigationView nav = findViewById(R.id.nav_view);\n        nav.setNavigationItemSelectedListener(item -> {{\n            label.setText(item.getTitle());\n            drawer.closeDrawer(GravityCompat.START);\n            return true;\n        }});\n    }}\n}}\n",
                    pkg
                )));
            }
        }
        "responsive_views" => {
            files.push(("app/src/main/res/layout/activity_main.xml".into(), "<LinearLayout xmlns:android=\"http://schemas.android.com/apk/res/android\" android:layout_width=\"match_parent\" android:layout_height=\"match_parent\" android:orientation=\"vertical\" android:padding=\"16dp\">\n    <ListView android:id=\"@+id/item_list\" android:layout_width=\"match_parent\" android:layout_height=\"0dp\" android:layout_weight=\"1\"/>\n    <TextView android:id=\"@+id/detail_text\" android:layout_width=\"match_parent\" android:layout_height=\"wrap_content\" android:paddingTop=\"12dp\" android:text=\"@string/pane_detail_hint\" android:textSize=\"16sp\"/>\n</LinearLayout>\n".into()));
            files.push(("app/src/main/res/layout-sw600dp/activity_main.xml".into(), "<LinearLayout xmlns:android=\"http://schemas.android.com/apk/res/android\" android:layout_width=\"match_parent\" android:layout_height=\"match_parent\" android:orientation=\"horizontal\" android:padding=\"16dp\">\n    <ListView android:id=\"@+id/item_list\" android:layout_width=\"260dp\" android:layout_height=\"match_parent\"/>\n    <TextView android:id=\"@+id/detail_text\" android:layout_width=\"0dp\" android:layout_height=\"match_parent\" android:layout_weight=\"1\" android:gravity=\"center\" android:text=\"@string/pane_detail_hint\" android:textSize=\"20sp\"/>\n</LinearLayout>\n".into()));
            if is_kt {
                files.push((format!("{}/MainActivity.kt", pkg_dir), format!(
                    "package {}\n\nimport android.os.Bundle\nimport android.widget.ArrayAdapter\nimport android.widget.ListView\nimport android.widget.TextView\nimport androidx.appcompat.app.AppCompatActivity\n\nclass MainActivity : AppCompatActivity() {{\n    override fun onCreate(savedInstanceState: Bundle?) {{\n        super.onCreate(savedInstanceState)\n        setContentView(R.layout.activity_main)\n        val items = (1..8).map {{ \"Item $it\" }}\n        val list = findViewById<ListView>(R.id.item_list)\n        val detail = findViewById<TextView>(R.id.detail_text)\n        list.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, items)\n        list.setOnItemClickListener {{ _, _, pos, _ -> detail.text = \"Selected: ${{items[pos]}}\" }}\n    }}\n}}\n",
                    pkg
                )));
            } else {
                files.push((format!("{}/MainActivity.java", pkg_dir), format!(
                    "package {};\n\nimport android.os.Bundle;\nimport android.widget.ArrayAdapter;\nimport android.widget.ListView;\nimport android.widget.TextView;\nimport androidx.appcompat.app.AppCompatActivity;\n\npublic class MainActivity extends AppCompatActivity {{\n    @Override\n    protected void onCreate(Bundle savedInstanceState) {{\n        super.onCreate(savedInstanceState);\n        setContentView(R.layout.activity_main);\n        String[] items = new String[8];\n        for (int i = 0; i < items.length; i++) items[i] = \"Item \" + (i + 1);\n        ListView list = findViewById(R.id.item_list);\n        TextView detail = findViewById(R.id.detail_text);\n        list.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, items));\n        list.setOnItemClickListener((parent, view, pos, id) -> detail.setText(\"Selected: \" + items[pos]));\n    }}\n}}\n",
                    pkg
                )));
            }
        }
        "compose" => {
            files.push((format!("{}/MainActivity.kt", pkg_dir), format!(
                "package {}\n\nimport android.os.Bundle\nimport androidx.activity.ComponentActivity\nimport androidx.activity.compose.setContent\nimport androidx.compose.foundation.layout.Arrangement\nimport androidx.compose.foundation.layout.Column\nimport androidx.compose.foundation.layout.fillMaxSize\nimport androidx.compose.foundation.layout.padding\nimport androidx.compose.material3.Button\nimport androidx.compose.material3.MaterialTheme\nimport androidx.compose.material3.Scaffold\nimport androidx.compose.material3.Text\nimport androidx.compose.runtime.Composable\nimport androidx.compose.runtime.getValue\nimport androidx.compose.runtime.mutableIntStateOf\nimport androidx.compose.runtime.remember\nimport androidx.compose.runtime.setValue\nimport androidx.compose.ui.Alignment\nimport androidx.compose.ui.Modifier\nimport androidx.compose.ui.tooling.preview.Preview\nimport androidx.compose.ui.unit.dp\n\nclass MainActivity : ComponentActivity() {{\n    override fun onCreate(savedInstanceState: Bundle?) {{\n        super.onCreate(savedInstanceState)\n        setContent {{ MaterialTheme {{ GreetingScreen(\"{}\") }} }}\n    }}\n}}\n\n@Composable\nfun GreetingScreen(title: String) {{\n    var count by remember {{ mutableIntStateOf(0) }}\n    Scaffold {{ inner ->\n        Column(\n            modifier = Modifier.fillMaxSize().padding(inner).padding(24.dp),\n            horizontalAlignment = Alignment.CenterHorizontally,\n            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),\n        ) {{\n            Text(title, style = MaterialTheme.typography.headlineMedium)\n            Text(\"Count: $count\", style = MaterialTheme.typography.bodyLarge)\n            Button(onClick = {{ count++ }}) {{ Text(\"Tap\") }}\n        }}\n    }}\n}}\n\n@Preview(showBackground = true)\n@Composable\nfun GreetingPreview() {{\n    MaterialTheme {{ GreetingScreen(\"{}\") }}\n}}\n",
                pkg, req.app_name, req.app_name
            )));
        }
        "native_cpp" => {
            let mangled = jni_mangle(pkg);
            files.push(("app/src/main/cpp/CMakeLists.txt".into(), "cmake_minimum_required(VERSION 3.22.1)\nproject(\"nativeapp\")\nadd_library(nativeapp SHARED native-lib.cpp)\nfind_library(log-lib log)\ntarget_link_libraries(nativeapp ${log-lib})\n".into()));
            files.push(("app/src/main/cpp/native-lib.cpp".into(), format!(
                "#include <jni.h>\n#include <string>\n\nextern \"C\" JNIEXPORT jstring JNICALL\nJava_{}_MainActivity_stringFromJNI(JNIEnv* env, jobject /* this */) {{\n    std::string hello = \"Hello from C++\";\n    return env->NewStringUTF(hello.c_str());\n}}\n",
                mangled
            )));
            files.push(("app/src/main/res/layout/activity_main.xml".into(), "<FrameLayout xmlns:android=\"http://schemas.android.com/apk/res/android\" android:layout_width=\"match_parent\" android:layout_height=\"match_parent\">\n    <TextView android:id=\"@+id/sample_text\" android:layout_width=\"wrap_content\" android:layout_height=\"wrap_content\" android:layout_gravity=\"center\" android:textSize=\"20sp\"/>\n</FrameLayout>\n".into()));
            if is_kt {
                files.push((format!("{}/MainActivity.kt", pkg_dir), format!(
                    "package {}\n\nimport android.os.Bundle\nimport android.widget.TextView\nimport androidx.appcompat.app.AppCompatActivity\n\nclass MainActivity : AppCompatActivity() {{\n    override fun onCreate(savedInstanceState: Bundle?) {{\n        super.onCreate(savedInstanceState)\n        setContentView(R.layout.activity_main)\n        findViewById<TextView>(R.id.sample_text).text = stringFromJNI()\n    }}\n    external fun stringFromJNI(): String\n    companion object {{ init {{ System.loadLibrary(\"nativeapp\") }} }}\n}}\n",
                    pkg
                )));
            } else {
                files.push((format!("{}/MainActivity.java", pkg_dir), format!(
                    "package {};\n\nimport android.os.Bundle;\nimport android.widget.TextView;\nimport androidx.appcompat.app.AppCompatActivity;\n\npublic class MainActivity extends AppCompatActivity {{\n    static {{ System.loadLibrary(\"nativeapp\"); }}\n    @Override\n    protected void onCreate(Bundle savedInstanceState) {{\n        super.onCreate(savedInstanceState);\n        setContentView(R.layout.activity_main);\n        ((TextView) findViewById(R.id.sample_text)).setText(stringFromJNI());\n    }}\n    public native String stringFromJNI();\n}}\n",
                    pkg
                )));
            }
        }
        "game_activity" => {
            let mangled = jni_mangle(pkg);
            files.push(("app/src/main/cpp/CMakeLists.txt".into(), "cmake_minimum_required(VERSION 3.22.1)\nproject(\"soragame\")\nadd_library(soragame SHARED game_engine.cpp)\nfind_library(gles-lib GLESv2)\nfind_library(log-lib log)\ntarget_link_libraries(soragame ${gles-lib} ${log-lib})\n".into()));
            files.push(("app/src/main/cpp/game_engine.cpp".into(), format!(
                "#include <GLES2/gl2.h>\n#include <jni.h>\n#include <cmath>\n\nstatic float g_time = 0.0f;\n\nextern \"C\" JNIEXPORT void JNICALL\nJava_{}_MainActivity_nativeRenderFrame(JNIEnv*, jobject) {{\n    g_time += 0.02f;\n    float r = 0.15f + 0.1f * std::sin(g_time);\n    float g = 0.25f + 0.15f * std::cos(g_time * 0.7f);\n    glClearColor(r, g, 0.55f, 1.0f);\n    glClear(GL_COLOR_BUFFER_BIT);\n}}\n",
                mangled
            )));
            if is_kt {
                files.push((format!("{}/MainActivity.kt", pkg_dir), format!(
                    "package {}\n\nimport android.opengl.GLSurfaceView\nimport android.os.Bundle\nimport androidx.appcompat.app.AppCompatActivity\nimport javax.microedition.khronos.egl.EGLConfig\nimport javax.microedition.khronos.opengles.GL10\n\nclass MainActivity : AppCompatActivity() {{\n    private lateinit var glView: GLSurfaceView\n    override fun onCreate(savedInstanceState: Bundle?) {{\n        super.onCreate(savedInstanceState)\n        glView = GLSurfaceView(this).apply {{\n            setEGLContextClientVersion(2)\n            setRenderer(object : GLSurfaceView.Renderer {{\n                override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {{}}\n                override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {{ gl?.glViewport(0, 0, width, height) }}\n                override fun onDrawFrame(gl: GL10?) {{ nativeRenderFrame() }}\n            }})\n        }}\n        setContentView(glView)\n    }}\n    override fun onResume() {{ super.onResume(); glView.onResume() }}\n    override fun onPause() {{ glView.onPause(); super.onPause() }}\n    external fun nativeRenderFrame()\n    companion object {{ init {{ System.loadLibrary(\"soragame\") }} }}\n}}\n",
                    pkg
                )));
            } else {
                files.push((format!("{}/MainActivity.java", pkg_dir), format!(
                    "package {};\n\nimport android.opengl.GLSurfaceView;\nimport android.os.Bundle;\nimport androidx.appcompat.app.AppCompatActivity;\nimport javax.microedition.khronos.egl.EGLConfig;\nimport javax.microedition.khronos.opengles.GL10;\n\npublic class MainActivity extends AppCompatActivity {{\n    static {{ System.loadLibrary(\"soragame\"); }}\n    private GLSurfaceView glView;\n    @Override\n    protected void onCreate(Bundle savedInstanceState) {{\n        super.onCreate(savedInstanceState);\n        glView = new GLSurfaceView(this);\n        glView.setEGLContextClientVersion(2);\n        glView.setRenderer(new GLSurfaceView.Renderer() {{\n            @Override public void onSurfaceCreated(GL10 gl, EGLConfig config) {{}}\n            @Override public void onSurfaceChanged(GL10 gl, int w, int h) {{ gl.glViewport(0, 0, w, h); }}\n            @Override public void onDrawFrame(GL10 gl) {{ nativeRenderFrame(); }}\n        }});\n        setContentView(glView);\n    }}\n    @Override protected void onResume() {{ super.onResume(); glView.onResume(); }}\n    @Override protected void onPause() {{ glView.onPause(); super.onPause(); }}\n    public native void nativeRenderFrame();\n}}\n",
                    pkg
                )));
            }
        }
        _ => {}
    }

    Ok(files)
}

fn build_app_gradle(req: &TemplateRequest, is_kt: bool, is_kts: bool, is_compose: bool, is_cpp: bool) -> String {
    let cmake_block = if is_cpp {
        if is_kts {
            "    externalNativeBuild { cmake { path = file(\"src/main/cpp/CMakeLists.txt\"); version = \"3.22.1\" } }\n"
        } else {
            "    externalNativeBuild { cmake { path file('src/main/cpp/CMakeLists.txt'); version '3.22.1' } }\n"
        }
    } else {
        ""
    };
    let deps = if is_compose {
        "    implementation(platform(\"androidx.compose:compose-bom:2025.06.01\"))\n    implementation(\"androidx.compose.material3:material3\")\n    implementation(\"androidx.compose.ui:ui-tooling-preview\")\n    implementation(\"androidx.activity:activity-compose:1.10.1\")\n    debugImplementation(\"androidx.compose.ui:ui-tooling\")\n"
    } else if is_kts {
        "    implementation(\"androidx.appcompat:appcompat:1.7.0\")\n    implementation(\"com.google.android.material:material:1.12.0\")\n    implementation(\"androidx.constraintlayout:constraintlayout:2.2.1\")\n"
    } else {
        "    implementation 'androidx.appcompat:appcompat:1.7.0'\n    implementation 'com.google.android.material:material:1.12.0'\n    implementation 'androidx.constraintlayout:constraintlayout:2.2.1'\n"
    };

    if is_kts {
        format!(
            "plugins {{\n    id(\"com.android.application\")\n{}{}}}\n\nandroid {{\n    namespace = \"{}\"\n    compileSdk = 36\n    defaultConfig {{\n        applicationId = \"{}\"\n        minSdk = {}\n        targetSdk = {}\n        versionCode = 1\n        versionName = \"1.0\"\n    }}\n    buildFeatures {{ compose = {} }}\n    compileOptions {{ sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }}\n{}{}}}\n\ndependencies {{\n{}}}\n",
            if is_kt || is_compose { "    id(\"org.jetbrains.kotlin.android\")\n" } else { "" },
            if is_compose { "    id(\"org.jetbrains.kotlin.plugin.compose\")\n" } else { "" },
            req.package_name,
            req.package_name,
            req.min_sdk,
            req.target_sdk,
            is_compose,
            if is_kt || is_compose { "    kotlinOptions { jvmTarget = \"17\" }\n" } else { "" },
            cmake_block,
            deps,
        )
    } else {
        format!(
            "plugins {{\n    id 'com.android.application'\n{}{}}}\n\nandroid {{\n    namespace '{}'\n    compileSdk 36\n    defaultConfig {{\n        applicationId '{}'\n        minSdk {}\n        targetSdk {}\n        versionCode 1\n        versionName '1.0'\n    }}\n    buildFeatures {{ compose {} }}\n    compileOptions {{ sourceCompatibility JavaVersion.VERSION_17; targetCompatibility JavaVersion.VERSION_17 }}\n{}{}}}\n\ndependencies {{\n{}}}\n",
            if is_kt || is_compose { "    id 'org.jetbrains.kotlin.android'\n" } else { "" },
            if is_compose { "    id 'org.jetbrains.kotlin.plugin.compose'\n" } else { "" },
            req.package_name,
            req.package_name,
            req.min_sdk,
            req.target_sdk,
            is_compose,
            if is_kt || is_compose { "    kotlinOptions { jvmTarget = '17' }\n" } else { "" },
            cmake_block,
            deps,
        )
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn generates_all_nine_templates_for_supported_languages() {
        let catalog = templates_catalog();
        let active: Vec<_> = catalog.iter().filter(|t| !t.coming_soon).collect();
        assert_eq!(active.len(), 9);
        assert_eq!(catalog.iter().filter(|t| t.coming_soon).count(), 3);

        for t in active {
            let langs: &[&str] = if t.kotlin_only { &["kotlin"] } else { &["kotlin", "java"] };
            for lang in langs {
                let files = generate_template_files(&TemplateRequest {
                    app_name: "Sample".into(),
                    package_name: "com.example.sample".into(),
                    template_id: t.id.clone(),
                    language: (*lang).into(),
                    min_sdk: t.min_sdk_floor.max(26),
                    target_sdk: 36,
                    build_script: "kts".into(),
                })
                .unwrap();
                assert!(files.iter().any(|(p, _)| p == "app/build.gradle.kts"));
                assert!(files.iter().any(|(p, _)| p == "app/src/main/AndroidManifest.xml"));
            }
        }
    }
}
