#!/usr/bin/env python3
# Copyright (c) 2026 DevProjekte and contributors
#
# This program and the accompanying materials are made available under the
# Eclipse Public License 2.0: https://www.eclipse.org/legal/epl-2.0/
#
# SPDX-License-Identifier: EPL-2.0

"""Fills site/feature.xml with version and license text: fill_feature.py <version> <target>"""
import sys
from xml.sax.saxutils import escape

text = open("site/feature.xml", encoding="utf-8").read()
license_text = open("LICENSE", encoding="utf-8").read().strip()
text = text.replace("@LICENSE@", escape(license_text)).replace("@VERSION@", sys.argv[1])
with open(sys.argv[2], "w", encoding="utf-8") as out:
    out.write(text)
