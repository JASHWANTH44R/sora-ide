use sora_core::templates::{generate_template_files, templates_catalog, TemplateRequest};
use std::fs;
use std::path::PathBuf;

#[test]
fn dump_templates_if_requested() {
    let Ok(out_root) = std::env::var("SORA_DUMP_TEMPLATES") else {
        return;
    };
    let root = PathBuf::from(out_root);
    let _ = fs::remove_dir_all(&root);
    for tpl in templates_catalog().into_iter().filter(|t| !t.coming_soon) {
        let langs: &[&str] = if tpl.kotlin_only { &["kotlin"] } else { &["kotlin", "java"] };
        for lang in langs {
            let dir = root.join(format!("{}-{}", tpl.id, lang));
            let files = generate_template_files(&TemplateRequest {
                app_name: "Smoke Test".into(),
                package_name: "com.sora.smoke".into(),
                template_id: tpl.id.clone(),
                language: (*lang).into(),
                min_sdk: tpl.min_sdk_floor.max(26),
                target_sdk: 36,
                build_script: "kts".into(),
            })
            .expect("template generation failed");
            for (rel, content) in files {
                let target = dir.join(rel);
                fs::create_dir_all(target.parent().unwrap()).unwrap();
                fs::write(target, content).unwrap();
            }
        }
    }
}
