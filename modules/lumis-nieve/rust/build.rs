use flate2::read::GzDecoder;
use std::{env, fs::File, io, path::PathBuf};

fn main() {
    let src = "../grammar/src";
    println!("cargo:rerun-if-changed={src}");
    let output = PathBuf::from(env::var_os("OUT_DIR").expect("Cargo OUT_DIR")).join("parser.c");
    let mut compressed =
        GzDecoder::new(File::open(format!("{src}/parser.c.gz")).expect("compressed parser"));
    io::copy(
        &mut compressed,
        &mut File::create(&output).expect("generated parser"),
    )
    .expect("decompress parser");
    cc::Build::new()
        .include(src)
        .file(output)
        .file(format!("{src}/scanner.c"))
        .compile("nieve");
}
