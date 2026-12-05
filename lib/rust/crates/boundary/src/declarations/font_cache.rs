//! `FontCacheNative`, the renderer's fallback faces kept between processes, answered by
//! awnative's `render_font_cache` module over `render::font_cache`, and `RendererFontCache`, the
//! Kotlin over it.

use crate::{API, Api, CLASS, Class, Element, MEMBER, METHOD, Member, Method, Param, Return};

const INTS: Param = Param::Array(Element::Int);

pub const FONT_CACHE_NATIVE: Class = Class {
    name: "FontCacheNative",
    doc: "The fallback faces' cache in libawnative, answered by \
          lib/rust/crates/awnative/src/render_font_cache.rs. [RendererFontCache] wraps it.",
    module: "render_font_cache",
    file: "font_cache",
    methods: &[
        Method {
            name: "key",
            params: &[
                ("inputs", Param::Strings),
                ("paths", Param::Strings),
                ("faces", INTS),
            ],
            returns: Return::Long,
            ..METHOD
        },
        Method {
            name: "read",
            params: &[
                ("file", Param::String),
                ("key", Param::Long),
                ("listed", Param::Strings),
            ],
            returns: Return::StringArrays,
            ..METHOD
        },
        Method {
            name: "write",
            params: &[
                ("file", Param::String),
                ("key", Param::Long),
                ("paths", Param::Strings),
                ("faces", INTS),
                ("scripts", Param::Strings),
            ],
            returns: Return::Boolean,
            ..METHOD
        },
    ],
    ..CLASS
};

pub const RENDERER_FONT_CACHE: Api = Api {
    name: "RendererFontCache",
    doc: "The platform's fallback faces for the renderer, as it last answered for this font set, \
          kept in the app's files so that a new process need not ask again \
          (lib/rust/crates/render/src/font_cache.rs, E73). Rust makes the key, writes the file \
          and decides whether a file can be used; Kotlin asks Android for what goes in.",
    module: "font_cache",
    native: "FontCacheNative",
    members: &[
        Member {
            name: "key",
            doc: "The key of the answer for [inputs], everything the question depends on besides \
                  the fonts, and the fonts the platform lists: face [faces] of each file in \
                  [paths]. Rust reads each file's size and modification time.",
            ..MEMBER
        },
        Member {
            name: "read",
            doc: "The faces kept in [file] under [key], as three arrays: their paths, their \
                  indexes in decimal and their scripts. Empty when the file is missing or cannot \
                  be used: not whole, of another version or key, or naming a file not in \
                  [listed], the paths the platform lists now.",
            ..MEMBER
        },
        Member {
            name: "write",
            doc: "Keeps the faces, face [faces] of each file in [paths] for each of [scripts], \
                  in [file] under [key]: written beside it, then renamed over it. False if a face \
                  could not be read back or the file could not be written.",
            ..MEMBER
        },
    ],
    ..API
};
