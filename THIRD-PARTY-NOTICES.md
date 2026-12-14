# Notices on inspirations, fonts and trademarks

Apart from the Noto Sans font and the Codicons (see below), this project contains no files, graphics
or source code from other projects. The folder, file and ABAP icons directly in `icons/` are drawn by
`tools/IconGen.java` from simple basic shapes. The following projects served as inspiration for look
and colors.

## Noto Sans (bundled)

Folder `fonts/Noto_Sans`: Copyright 2022 The Noto Project Authors
(https://github.com/notofonts/latin-greek-cyrillic). The font is licensed under the
SIL Open Font License 1.1; the full license text is in `fonts/Noto_Sans/OFL.txt`
and is shipped with the plugin. The font files are unmodified.

## Codicons (bundled)

Folder `icons/codicons`: the icon font "Codicons" of Visual Studio Code, version 0.0.46-24
(npm package `@vscode/codicons`), Copyright (c) Microsoft Corporation,
https://github.com/microsoft/vscode-codicons. The icons are licensed under the
Creative Commons Attribution 4.0 International license (CC BY 4.0); the full license text is in
`icons/codicons/LICENSE` and is shipped with the plugin
(https://creativecommons.org/licenses/by/4.0/).

Changes: the SVG files are stored unmodified. At runtime the plugin colors them
(`currentColor` is replaced by a theme color) and scales them to 16 px. Which icon is used for which
Eclipse function is listed in `icons/icon-map.txt`. Microsoft does not endorse this project.

## IntelliJ Platform Icons (New UI)

The style (flat shapes, thin light outline) and the color values of the icons are modeled after
the icons of the IntelliJ Platform. According to their files, these are published under the
Apache License 2.0: Copyright 2000–2022 JetBrains s.r.o. and contributors,
https://github.com/JetBrains/intellij-community (folder `platform/icons`),
license text: https://www.apache.org/licenses/LICENSE-2.0

The icons of this project are original drawings, not copies or derivatives of those files.
This notice is included because the design deliberately follows them.

## Material Theme

The color palette of the editor and the user interface is modeled after the
"Material Darker" variant of the Material Theme project (MIT License).

## Trademarks

- JetBrains, IntelliJ and IntelliJ IDEA are trademarks of JetBrains s.r.o.
- Eclipse is a trademark of the Eclipse Foundation, Inc.
- SAP and ABAP are trademarks of SAP SE.

This project is not affiliated with, endorsed or sponsored by any of these companies or
organizations. The names are used only to describe what the plugin works with or what its
look is modeled after.

- Visual Studio Code is a trademark of Microsoft Corporation.
- The Codicons set in `icons/codicons` also contains logos of other products and companies
  (e.g. GitHub, Microsoft, Azure, Copilot, OpenAI, Claude, Gemini, Twitter, Python, Ruby). They are
  trademarks of their owners, are shipped only as part of the unmodified set and are not shown by the
  plugin. The CC BY 4.0 license does not grant any trademark rights.

The plugin does not ship any icons or files from Eclipse or SAP. It only reads the original
icons at runtime from the installed Eclipse environment in order to recognize them.
