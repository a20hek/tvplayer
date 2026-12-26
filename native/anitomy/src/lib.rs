use anitomy_ng::{parse, Options};
use jni::errors::LogErrorAndDefault;
use jni::objects::{JClass, JObjectArray, JString};
use jni::refs::IntoAuto;
use jni::EnvUnowned;

// Preserve duplicate fields such as episode ranges. Java owns the returned array;
// Rust allocations and temporary JNI references stay local to this call.
#[no_mangle]
pub extern "system" fn Java_app_mpvnova_player_AnitomyNg_parseNative<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
    input: JString<'local>,
) -> JObjectArray<'local, JString<'local>> {
    let outcome = unowned_env.with_env(|env| -> jni::errors::Result<_> {
        let filename = input.try_to_string(env)?;
        let elements = parse(&filename, Options::default());
        let result = JObjectArray::<JString>::new(env, elements.len() * 2, JString::null())?;
        for (index, element) in elements.iter().enumerate() {
            let kind = env.new_string(element.kind.as_str())?.auto();
            let value = env.new_string(&element.value)?.auto();
            result.set_element(env, index * 2, &kind)?;
            result.set_element(env, index * 2 + 1, &value)?;
        }
        Ok(result)
    });
    // Java gets null after an error or a panic.
    outcome.resolve::<LogErrorAndDefault>()
}
