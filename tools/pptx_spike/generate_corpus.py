#!/usr/bin/env python3
"""Generate the committed synthetic PPTX corpus for the P0.7 feasibility spike.

Raw PresentationML is written directly (no third-party PPTX writer) so the package
structure under test stays visible, deterministic and reproducible.

Usage:
    python tools/pptx_spike/generate_corpus.py

Writes to:
    app/src/test/resources/pptx/          JVM unit-test corpus
    app/src/androidTest/assets/pptx/      instrumented probe corpus
"""

from __future__ import annotations

import pathlib
import struct
import zlib
import zipfile

REPO_ROOT = pathlib.Path(__file__).resolve().parents[2]
TARGETS = [
    REPO_ROOT / "app/src/test/resources/pptx",
    REPO_ROOT / "app/src/androidTest/assets/pptx",
]

P_NS = "http://schemas.openxmlformats.org/presentationml/2006/main"
A_NS = "http://schemas.openxmlformats.org/drawingml/2006/main"
R_NS = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
C_NS = "http://schemas.openxmlformats.org/drawingml/2006/chart"
REL_NS = "http://schemas.openxmlformats.org/package/2006/relationships"
CT_NS = "http://schemas.openxmlformats.org/package/2006/content-types"
DOC_REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"

SLIDE_W = 12192000
SLIDE_H = 6858000


def content_types(extra_overrides: dict[str, str] | None = None) -> str:
    overrides = {
        "/ppt/presentation.xml": "application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml",
        "/ppt/slides/slide1.xml": "application/vnd.openxmlformats-officedocument.presentationml.slide+xml",
        "/ppt/slides/slide2.xml": "application/vnd.openxmlformats-officedocument.presentationml.slide+xml",
        "/ppt/slides/slide3.xml": "application/vnd.openxmlformats-officedocument.presentationml.slide+xml",
        "/ppt/slideLayouts/slideLayout1.xml": "application/vnd.openxmlformats-officedocument.presentationml.slideLayout+xml",
        "/ppt/slideMasters/slideMaster1.xml": "application/vnd.openxmlformats-officedocument.presentationml.slideMaster+xml",
        "/ppt/theme/theme1.xml": "application/vnd.openxmlformats-officedocument.theme+xml",
        "/ppt/charts/chart1.xml": "application/vnd.openxmlformats-officedocument.drawingml.chart+xml",
        "/ppt/notesSlides/notesSlide1.xml": "application/vnd.openxmlformats-officedocument.presentationml.notesSlide+xml",
        "/docProps/core.xml": "application/vnd.openxmlformats-package.core-properties+xml",
        "/docProps/app.xml": "application/vnd.openxmlformats-officedocument.extended-properties+xml",
    }
    overrides.update(extra_overrides or {})
    lines = [
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>',
        f'<Types xmlns="{CT_NS}">',
        '  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>',
        '  <Default Extension="xml" ContentType="application/xml"/>',
        '  <Default Extension="png" ContentType="image/png"/>',
        '  <Default Extension="mp4" ContentType="video/mp4"/>',
    ]
    for part, kind in overrides.items():
        lines.append(f'  <Override PartName="{part}" ContentType="{kind}"/>')
    lines.append("</Types>")
    return "\n".join(lines)


def root_rels() -> str:
    return f"""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="{REL_NS}">
  <Relationship Id="rId1" Type="{DOC_REL}/officeDocument" Target="ppt/presentation.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/>
  <Relationship Id="rId3" Type="{DOC_REL}/extended-properties" Target="docProps/app.xml"/>
</Relationships>"""


def presentation_rels(slide_count: int) -> str:
    rels = [
        f'  <Relationship Id="rIdMaster" Type="{DOC_REL}/slideMaster" Target="slideMasters/slideMaster1.xml"/>',
        f'  <Relationship Id="rIdTheme" Type="{DOC_REL}/theme" Target="theme/theme1.xml"/>',
    ]
    for index in range(1, slide_count + 1):
        rels.append(
            f'  <Relationship Id="rIdSlide{index}" Type="{DOC_REL}/slide" '
            f'Target="slides/slide{index}.xml"/>'
        )
    return (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>\n'
        f'<Relationships xmlns="{REL_NS}">\n'
        + "\n".join(rels)
        + "\n</Relationships>"
    )


def presentation_xml(slide_count: int) -> str:
    slide_ids = "\n".join(
        f'    <p:sldId id="{255 + index}" r:id="rIdSlide{index}"/>'
        for index in range(1, slide_count + 1)
    )
    return f"""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:presentation xmlns:a="{A_NS}" xmlns:r="{R_NS}" xmlns:p="{P_NS}">
  <p:sldMasterIdLst><p:sldMasterId id="2147483648" r:id="rIdMaster"/></p:sldMasterIdLst>
  <p:sldIdLst>
{slide_ids}
  </p:sldIdLst>
  <p:sldSz cx="{SLIDE_W}" cy="{SLIDE_H}"/>
  <p:notesSz cx="6858000" cy="9144000"/>
</p:presentation>"""


def core_props(title: str, subject: str) -> str:
    return f"""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<cp:coreProperties
    xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties"
    xmlns:dc="http://purl.org/dc/elements/1.1/"
    xmlns:dcterms="http://purl.org/dc/terms/"
    xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">
  <dc:title>{title}</dc:title>
  <dc:creator>Universal Document Studio</dc:creator>
  <dc:subject>{subject}</dc:subject>
  <cp:keywords>spike, ooxml, pptx</cp:keywords>
  <dcterms:created xsi:type="dcterms:W3CDTF">2026-12-13T00:00:00Z</dcterms:created>
  <dcterms:modified xsi:type="dcterms:W3CDTF">2026-12-13T00:00:00Z</dcterms:modified>
</cp:coreProperties>"""


def app_props() -> str:
    return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Properties xmlns="http://schemas.openxmlformats.org/officeDocument/2006/extended-properties">
  <Application>Universal Document Studio spike generator</Application>
  <Slides>3</Slides>
</Properties>"""


def theme_xml() -> str:
    accents = "\n".join(
        f'    <a:accent{n}><a:srgbClr val="{"1F5C99" if n % 2 else "2E8B57"}"/></a:accent{n}>'
        for n in range(1, 7)
    )
    return f"""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<a:theme xmlns:a="{A_NS}" name="Spike Theme">
  <a:themeElements>
    <a:clrScheme name="Spike">
      <a:dk1><a:srgbClr val="000000"/></a:dk1>
      <a:lt1><a:srgbClr val="FFFFFF"/></a:lt1>
      <a:dk2><a:srgbClr val="1F1F1F"/></a:dk2>
      <a:lt2><a:srgbClr val="F2F2F2"/></a:lt2>
{accents}
      <a:hlink><a:srgbClr val="0563C1"/></a:hlink>
      <a:folHlink><a:srgbClr val="954F72"/></a:folHlink>
    </a:clrScheme>
    <a:fontScheme name="Spike">
      <a:majorFont><a:latin typeface="Calibri"/></a:majorFont>
      <a:minorFont><a:latin typeface="Calibri"/></a:minorFont>
    </a:fontScheme>
    <a:fmtScheme name="Spike">
      <a:fillStyleLst/>
      <a:lnStyleLst/>
      <a:effectStyleLst/>
      <a:bgFillStyleLst/>
    </a:fmtScheme>
  </a:themeElements>
</a:theme>"""


def slide_master() -> str:
    return f"""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:sldMaster xmlns:a="{A_NS}" xmlns:r="{R_NS}" xmlns:p="{P_NS}">
  <p:cSld name="Spike Master">
    <p:spTree>
      <p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>
      <p:grpSpPr/>
    </p:spTree>
  </p:cSld>
  <p:clrMap bg1="lt1" tx1="dk1" bg2="lt2" tx2="dk2" accent1="accent1" accent2="accent2" accent3="accent3" accent4="accent4" accent5="accent5" accent6="accent6" hlink="hlink" folHlink="folHlink"/>
  <p:sldLayoutIdLst><p:sldLayoutId id="2147483649" r:id="rIdLayout"/></p:sldLayoutIdLst>
</p:sldMaster>"""


def slide_master_rels() -> str:
    return f"""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="{REL_NS}">
  <Relationship Id="rIdLayout" Type="{DOC_REL}/slideLayout" Target="../slideLayouts/slideLayout1.xml"/>
  <Relationship Id="rIdTheme" Type="{DOC_REL}/theme" Target="../theme/theme1.xml"/>
</Relationships>"""


def slide_layout() -> str:
    return f"""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:sldLayout xmlns:a="{A_NS}" xmlns:r="{R_NS}" xmlns:p="{P_NS}" type="blank">
  <p:cSld name="Blank">
    <p:spTree>
      <p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>
      <p:grpSpPr/>
    </p:spTree>
  </p:cSld>
  <p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr>
</p:sldLayout>"""


def slide_layout_rels() -> str:
    return f"""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="{REL_NS}">
  <Relationship Id="rIdMaster" Type="{DOC_REL}/slideMaster" Target="../slideMasters/slideMaster1.xml"/>
</Relationships>"""


def slide_wrapper(sp_tree: str, show: bool = True, extra: str = "") -> str:
    show_attr = "" if show else ' show="0"'
    return f"""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:sld xmlns:a="{A_NS}" xmlns:r="{R_NS}" xmlns:p="{P_NS}"{show_attr}>
  <p:cSld>
    <p:spTree>
      <p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>
      <p:grpSpPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/><a:chOff x="0" y="0"/><a:chExt cx="0" cy="0"/></a:xfrm></p:grpSpPr>
{sp_tree}
    </p:spTree>
  </p:cSld>
  <p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr>
{extra}
</p:sld>"""


def text_shape(
    shape_id: int,
    name: str,
    x: int,
    y: int,
    width: int,
    height: int,
    paragraphs: str,
    placeholder: str | None = None,
    prst: str = "rect",
    fill: str | None = None,
) -> str:
    ph = f'<p:ph type="{placeholder}"/>' if placeholder else ""
    fill_xml = (
        f'<a:solidFill><a:srgbClr val="{fill}"/></a:solidFill>' if fill else ""
    )
    return f"""      <p:sp>
        <p:nvSpPr><p:cNvPr id="{shape_id}" name="{name}"/><p:cNvSpPr/><p:nvPr>{ph}</p:nvPr></p:nvSpPr>
        <p:spPr>
          <a:xfrm><a:off x="{x}" y="{y}"/><a:ext cx="{width}" cy="{height}"/></a:xfrm>
          <a:prstGeom prst="{prst}"><a:avLst/></a:prstGeom>
          {fill_xml}
        </p:spPr>
        <p:txBody><a:bodyPr/><a:lstStyle/>{paragraphs}</p:txBody>
      </p:sp>"""


def run(text: str, bold: bool = False, italic: bool = False, size: int = 1800) -> str:
    props = f' sz="{size}"'
    if bold:
        props += ' b="1"'
    if italic:
        props += ' i="1"'
    return f'<a:r><a:rPr lang="en-US"{props}/><a:t>{text}</a:t></a:r>'


def paragraph(runs: str, bullet: str | None = None, level: int = 0) -> str:
    bullet_xml = ""
    if bullet == "char":
        bullet_xml = f'<a:buChar char="&#8226;"/>'
    elif bullet == "num":
        bullet_xml = '<a:buAutoNum type="arabicPeriod"/>'
    return f'<a:p><a:pPr lvl="{level}">{bullet_xml}</a:pPr>{runs}</a:p>'


def picture(shape_id: int, name: str, description: str, embed: str, media_link: str | None = None) -> str:
    video = f'<a:videoFile r:link="{media_link}"/>' if media_link else ""
    return f"""      <p:pic>
        <p:nvPicPr>
          <p:cNvPr id="{shape_id}" name="{name}" descr="{description}"/>
          <p:cNvPicPr/>
          <p:nvPr>{video}</p:nvPr>
        </p:nvPicPr>
        <p:blipFill><a:blip r:embed="{embed}"/><a:stretch><a:fillRect/></a:stretch></p:blipFill>
        <p:spPr>
          <a:xfrm><a:off x="838200" y="5207000"/><a:ext cx="914400" cy="914400"/></a:xfrm>
          <a:prstGeom prst="rect"><a:avLst/></a:prstGeom>
        </p:spPr>
      </p:pic>"""


def chart_frame(shape_id: int, name: str, chart_rid: str) -> str:
    return f"""      <p:graphicFrame>
        <p:nvGraphicFramePr><p:cNvPr id="{shape_id}" name="{name}"/><p:cNvGraphicFramePr/><p:nvPr/></p:nvGraphicFramePr>
        <p:xfrm><a:off x="5000000" y="3800000"/><a:ext cx="6000000" cy="2500000"/></p:xfrm>
        <a:graphic><a:graphicData uri="{C_NS}"><c:chart xmlns:c="{C_NS}" r:id="{chart_rid}"/></a:graphicData></a:graphic>
      </p:graphicFrame>"""


def table_cell(text: str) -> str:
    return (
        "<a:tc><a:txBody><a:bodyPr/><a:lstStyle/>"
        f'<a:p><a:r><a:rPr lang="en-US"/><a:t>{text}</a:t></a:r></a:p>'
        "</a:txBody><a:tcPr/></a:tc>"
    )


def table_frame(shape_id: int, rows: list[list[str]]) -> str:
    trs = "\n".join(
        f'          <a:tr h="370840">{"".join(table_cell(cell) for cell in row)}</a:tr>'
        for row in rows
    )
    columns = len(rows[0])
    grid = "".join('<a:gridCol w="4000000"/>' for _ in range(columns))
    return f"""      <p:graphicFrame>
        <p:nvGraphicFramePr><p:cNvPr id="{shape_id}" name="Table 1"/><p:cNvGraphicFramePr/><p:nvPr/></p:nvGraphicFramePr>
        <p:xfrm><a:off x="838200" y="1600200"/><a:ext cx="8000000" cy="3000000"/></p:xfrm>
        <a:graphic><a:graphicData uri="{A_NS}">
          <a:tbl>
            <a:tblGrid>{grid}</a:tblGrid>
{trs}
          </a:tbl>
        </a:graphicData></a:graphic>
      </p:graphicFrame>"""


def group_shape() -> str:
    child_one = text_shape(
        20, "Group note A", 838200, 4000000, 1500000, 500000,
        paragraph(run("Grouped note", size=1200)), prst="roundRect", fill="2E8B57",
    )
    child_two = text_shape(
        21, "Group note B", 2500000, 4000000, 1500000, 500000,
        paragraph(run("Second grouped note", size=1200)), prst="ellipse", fill="8B2E57",
    )
    return f"""      <p:grpSp>
        <p:nvGrpSpPr><p:cNvPr id="19" name="Group 1"/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>
        <p:grpSpPr><a:xfrm><a:off x="838200" y="4000000"/><a:ext cx="3163800" cy="500000"/><a:chOff x="838200" y="4000000"/><a:chExt cx="3163800" cy="500000"/></a:xfrm></p:grpSpPr>
{child_one}
{child_two}
      </p:grpSp>"""


def connector() -> str:
    return f"""      <p:cxnSp>
        <p:nvCxnSpPr><p:cNvPr id="30" name="Connector 1"/><p:cNvCxnSpPr/><p:nvPr/></p:nvCxnSpPr>
        <p:spPr>
          <a:xfrm><a:off x="838200" y="4600000"/><a:ext cx="3000000" cy="0"/></a:xfrm>
          <a:prstGeom prst="line"><a:avLst/></a:prstGeom>
          <a:ln w="25400"><a:solidFill><a:srgbClr val="1F5C99"/></a:solidFill></a:ln>
        </p:spPr>
      </p:cxnSp>"""


def slide1_xml() -> str:
    title = text_shape(
        2, "Title 1", 838200, 365125, 10515600, 1325563,
        paragraph(run("Universal Document Studio PPTX Spike", bold=True, size=4000)),
        placeholder="title",
    )
    body = text_shape(
        3, "Content 1", 838200, 1800000, 5000000, 1500000,
        paragraph(run("First bullet paragraph", size=1800), bullet="char", level=0)
        + paragraph(run("Second bullet paragraph with ", size=1800) + run("bold", bold=True), bullet="num", level=1),
        placeholder="body",
    )
    box = text_shape(
        4, "Decision box", 6500000, 1800000, 2400000, 1200000,
        paragraph(run("Native OOXML parsing", bold=True, size=1400)),
        prst="roundRect", fill="1F5C99",
    )
    return slide_wrapper(
        "\n".join(
            [
                title,
                body,
                box,
                picture(8, "spike.png", "Spike red square", "rIdImage"),
                chart_frame(9, "Chart 1", "rIdChart"),
                group_shape(),
            ]
        )
    )


def slide2_xml() -> str:
    heading = text_shape(
        2, "Title 2", 838200, 365125, 10515600, 1000000,
        paragraph(run("Slide two: tables and notes", bold=True, size=3200)),
        placeholder="title",
    )
    return slide_wrapper(
        "\n".join(
            [
                heading,
                table_frame(3, [["Header A", "Header B"], ["Cell A1", "Cell B1"], ["Cell A2", "Cell B2"]]),
            ]
        )
    )


def slide3_xml() -> str:
    title = text_shape(
        2, "Myanmar title", 838200, 365125, 10515600, 1200000,
        paragraph(run("\u1019\u103c\u1014\u103a\u1019\u102c \u1010\u1004\u103a\u101e\u102c\u1038", bold=True, size=3200)),
        placeholder="title",
    )
    body = text_shape(
        3, "Myanmar body", 838200, 1800000, 6000000, 900000,
        paragraph(run("\u1012\u102e\u1000\u1031\u102c\u103a\u1010\u103d\u1032\u1019\u103e\u102c \u1005\u102c\u1000\u102c\u1038\u1019\u103b\u102c\u1038", size=1600)),
    )
    video = picture(4, "clip.mp4", "Video placeholder", "rIdImage", media_link="rIdMedia")
    shapes = "\n".join([title, body, video, connector()])
    effects = '<p:transition spd="med"/>\n  <p:timing><p:tnLst/></p:timing>'
    return slide_wrapper(shapes, show=False, extra=effects)


def slide1_rels() -> str:
    return f"""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="{REL_NS}">
  <Relationship Id="rIdLayout" Type="{DOC_REL}/slideLayout" Target="../slideLayouts/slideLayout1.xml"/>
  <Relationship Id="rIdImage" Type="{DOC_REL}/image" Target="../media/spike.png"/>
  <Relationship Id="rIdChart" Type="{DOC_REL}/chart" Target="../charts/chart1.xml"/>
</Relationships>"""


def slide2_rels() -> str:
    return f"""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="{REL_NS}">
  <Relationship Id="rIdLayout" Type="{DOC_REL}/slideLayout" Target="../slideLayouts/slideLayout1.xml"/>
  <Relationship Id="rIdNotes" Type="{DOC_REL}/notesSlide" Target="../notesSlides/notesSlide1.xml"/>
</Relationships>"""


def slide3_rels() -> str:
    return f"""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="{REL_NS}">
  <Relationship Id="rIdLayout" Type="{DOC_REL}/slideLayout" Target="../slideLayouts/slideLayout1.xml"/>
  <Relationship Id="rIdImage" Type="{DOC_REL}/image" Target="../media/spike.png"/>
  <Relationship Id="rIdMedia" Type="{DOC_REL}/video" Target="../media/clip.mp4"/>
</Relationships>"""


def chart_xml() -> str:
    def series(name: str, values: list[int]) -> str:
        cats = "".join(
            f'<c:pt idx="{index}"><c:v>{label}</c:v></c:pt>'
            for index, label in enumerate(["Q1", "Q2", "Q3"])
        )
        nums = "".join(
            f'<c:pt idx="{index}"><c:v>{value}</c:v></c:pt>'
            for index, value in enumerate(values)
        )
        return f"""        <c:ser>
          <c:idx val="0"/><c:order val="0"/>
          <c:tx><c:strRef><c:f>Sheet1!$B$1</c:f><c:strCache><c:ptCount val="1"/><c:pt idx="0"><c:v>{name}</c:v></c:pt></c:strCache></c:strRef></c:tx>
          <c:cat><c:strRef><c:f>Sheet1!$A$2:$A$4</c:f><c:strCache><c:ptCount val="3"/>{cats}</c:strCache></c:strRef></c:cat>
          <c:val><c:numRef><c:f>Sheet1!$B$2:$B$4</c:f><c:numCache><c:formatCode>General</c:formatCode><c:ptCount val="3"/>{nums}</c:numCache></c:numRef></c:val>
        </c:ser>"""

    return f"""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<c:chartSpace xmlns:c="{C_NS}" xmlns:a="{A_NS}" xmlns:r="{R_NS}">
  <c:chart>
    <c:title><c:tx><c:rich><a:bodyPr/><a:p><a:r><a:t>Revenue</a:t></a:r></a:p></c:rich></c:tx></c:title>
    <c:plotArea>
      <c:barChart>
        <c:barDir val="col"/>
        <c:grouping val="clustered"/>
        {series("Current", [10, 20, 30])}
        {series("Previous", [5, 15, 25])}
        <c:axId val="1"/><c:axId val="2"/>
      </c:barChart>
      <c:catAx><c:axId val="1"/></c:catAx>
      <c:valAx><c:axId val="2"/></c:valAx>
    </c:plotArea>
  </c:chart>
</c:chartSpace>"""


def notes_slide() -> str:
    return f"""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:notes xmlns:a="{A_NS}" xmlns:r="{R_NS}" xmlns:p="{P_NS}">
  <p:cSld><p:spTree>
    <p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>
    <p:grpSpPr/>
    <p:sp>
      <p:nvSpPr><p:cNvPr id="2" name="Notes"/><p:cNvSpPr/><p:nvPr><p:ph type="body"/></p:nvPr></p:nvSpPr>
      <p:spPr/>
      <p:txBody><a:bodyPr/><a:lstStyle/><a:p><a:r><a:t>Speaker notes text</a:t></a:r></a:p></p:txBody>
    </p:sp>
  </p:spTree></p:cSld>
</p:notes>"""


def png_bytes() -> bytes:
    width = height = 4
    raw = b"".join(b"\x00" + b"\xd0\x20\x20\xff" * width for _ in range(height))

    def chunk(kind: bytes, payload: bytes) -> bytes:
        body = kind + payload
        return struct.pack(">I", len(payload)) + body + struct.pack(">I", zlib.crc32(body))

    header = struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0)
    return (
        b"\x89PNG\r\n\x1a\n"
        + chunk(b"IHDR", header)
        + chunk(b"IDAT", zlib.compress(raw, 9))
        + chunk(b"IEND", b"")
    )


def package_parts(slide_count: int, title: str, subject: str) -> dict[str, str | bytes]:
    parts: dict[str, str | bytes] = {
        "[Content_Types].xml": content_types(),
        "_rels/.rels": root_rels(),
        "docProps/core.xml": core_props(title, subject),
        "docProps/app.xml": app_props(),
        "ppt/presentation.xml": presentation_xml(slide_count),
        "ppt/_rels/presentation.xml.rels": presentation_rels(slide_count),
        "ppt/slideMasters/slideMaster1.xml": slide_master(),
        "ppt/slideMasters/_rels/slideMaster1.xml.rels": slide_master_rels(),
        "ppt/slideLayouts/slideLayout1.xml": slide_layout(),
        "ppt/slideLayouts/_rels/slideLayout1.xml.rels": slide_layout_rels(),
        "ppt/theme/theme1.xml": theme_xml(),
        "ppt/slides/slide1.xml": slide1_xml(),
        "ppt/slides/slide2.xml": slide2_xml(),
        "ppt/slides/_rels/slide1.xml.rels": slide1_rels(),
        "ppt/slides/_rels/slide2.xml.rels": slide2_rels(),
        "ppt/charts/chart1.xml": chart_xml(),
        "ppt/notesSlides/notesSlide1.xml": notes_slide(),
        "ppt/media/spike.png": png_bytes(),
        "customXml/item1.xml": '<?xml version="1.0"?><spike-custom>pptx</spike-custom>',
    }
    if slide_count >= 3:
        parts["ppt/slides/slide3.xml"] = slide3_xml()
        parts["ppt/slides/_rels/slide3.xml.rels"] = slide3_rels()
        parts["ppt/media/clip.mp4"] = b"\x00\x00\x00\x18ftypmp42spike-media"
    return parts


def write_package(path: pathlib.Path, parts: dict[str, str | bytes]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(path, "w", zipfile.ZIP_DEFLATED) as archive:
        for name, data in parts.items():
            payload = data.encode("utf-8") if isinstance(data, str) else data
            info = zipfile.ZipInfo(name, date_time=(2026, 12, 13, 0, 0, 0))
            info.compress_type = zipfile.ZIP_DEFLATED
            archive.writestr(info, payload)


def main() -> None:
    for directory in TARGETS:
        write_package(
            directory / "spike_basic.pptx",
            package_parts(3, "PPTX spike basic", "P0.7 corpus"),
        )
        print(f"wrote {directory / 'spike_basic.pptx'}")


if __name__ == "__main__":
    main()
