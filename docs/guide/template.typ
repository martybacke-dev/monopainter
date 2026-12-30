// Monopainter User's Guide — Pure-Grayscale 3:4 Supernote Book Template
// Page size: 135mm x 180mm (exact 3:4 aspect ratio matching Manta 10.7" & Nomad 7.8")

#let ink = rgb("#000000")
#let charcoal = rgb("#1f1f1f")
#let muted = rgb("#555555")
#let rule_gray = rgb("#bbbbbb")
#let tint = rgb("#f2f2f2")
#let tint_dark = rgb("#e6e6e6")

// Inline app icon helper from converted SVG vector drawables
#let ic(name, size: 12pt) = box(
  baseline: 22%,
  image("icons/ic_" + name + ".svg", width: size, height: size),
)

// Index term anchor (invisible metadata collected by render_index)
#let idx(term) = [#metadata(term) <idx-entry>]

// Numbered circular callout badge (used both on annotated screenshots and in legends)
#let pin(num, size: 13pt) = box(
  width: size,
  height: size,
  radius: size / 2,
  fill: ink,
  stroke: 0.9pt + white,
  baseline: 20%,
  align(center + horizon, text(fill: white, size: size * 0.62, weight: "bold")[#num]),
)

// Callout box for pro tips & e-ink insights
#let callout(title, body) = block(
  width: 100%,
  breakable: false,
  inset: (left: 9pt, right: 9pt, top: 7pt, bottom: 7pt),
  fill: tint,
  stroke: (left: 2.5pt + ink, top: 0.5pt + rule_gray, right: 0.5pt + rule_gray, bottom: 0.5pt + rule_gray),
  radius: (right: 3pt),
  above: 8pt,
  below: 9pt,
)[
  #text(weight: "bold", size: 9.2pt, fill: ink)[#title]
  #v(2pt)
  #set text(size: 8.8pt, fill: charcoal)
  #body
]

// Important / caution box with crisp double border
#let note_box(title, body) = block(
  width: 100%,
  breakable: false,
  inset: 8pt,
  fill: white,
  stroke: 1.2pt + ink,
  radius: 3pt,
  above: 8pt,
  below: 9pt,
)[
  #text(weight: "bold", size: 9.2pt, fill: ink, tracking: 0.3pt)[#upper(title)]
  #v(2pt)
  #set text(size: 8.8pt, fill: charcoal)
  #body
]

// Framed UI screenshot or diagram figure with crisp e-ink border and caption
#let ui_figure(path, caption, width: 92%, max_height: none) = block(breakable: false, width: 100%, above: 6pt, below: 8pt)[
  #figure(
    caption: text(size: 8.2pt, fill: muted, style: "italic")[#caption],
    gap: 5pt,
    block(
      stroke: 0.8pt + ink,
      radius: 3pt,
      inset: 3pt,
      fill: white,
      clip: true,
      if max_height != none {
        image(path, width: width, height: max_height, fit: "contain")
      } else {
        image(path, width: width)
      },
    ),
  )
]

// Side-by-side layout: screenshot/graphic alongside explanatory text
#let side_by_side(img_path, img_caption, body, img_width: 46%) = block(
  breakable: false,
  above: 7pt,
  below: 8pt,
)[
  #grid(
    columns: (img_width, 1fr),
    column-gutter: 10pt,
    align: (top, top),
    [
      #block(
        stroke: 0.8pt + ink,
        radius: 3pt,
        inset: 2pt,
        fill: white,
        image(img_path, width: 100%),
      )
      #v(2pt)
      #align(center, text(size: 7.8pt, fill: muted, style: "italic")[#img_caption])
    ],
    [
      #body
    ],
  )
]

// Full-page / dramatic part opener banner
#let part_opener(part_num, title, subtitle) = {
  pagebreak(weak: true)
  block(
    width: 100%,
    inset: (top: 10pt, bottom: 10pt, left: 10pt, right: 10pt),
    fill: ink,
    radius: 4pt,
    below: 12pt,
  )[
    #text(fill: rgb("#cccccc"), size: 8.5pt, weight: "bold", tracking: 1.4pt)[#upper(part_num)]
    #v(2pt)
    #show heading.where(level: 1): it => text(fill: white, size: 16pt, weight: "bold")[#it.body]
    #heading(level: 1, outlined: true)[#title]
    #v(2pt)
    #text(fill: rgb("#e0e0e0"), size: 9pt)[#subtitle]
  ]
}

// Styled compact reference table for e-ink clarity
#let spec_table(columns, headers, ..rows) = block(
  breakable: true,
  above: 6pt,
  below: 9pt,
)[
  #set text(size: 8.5pt)
  #table(
    columns: columns,
    inset: (x: 5pt, y: 4.5pt),
    stroke: (x, y) => (
      top: if y == 0 { 1.2pt + ink } else { 0.4pt + rule_gray },
      bottom: if y == 0 { 1pt + ink } else { 0.4pt + rule_gray },
      left: none,
      right: none,
    ),
    fill: (_, y) => if y == 0 { tint_dark } else if calc.odd(y) { white } else { rgb("#fafafa") },
    table.header(..headers.map(h => text(weight: "bold", fill: ink)[#h])),
    ..rows,
  )
]

// Dynamic Hyperlinked Alphabetical Index renderer (queries all <idx-entry> tags)
#let render_index() = context {
  let entries = query(<idx-entry>)
  let groups = (:)
  for e in entries {
    let term = e.value
    let loc = e.location()
    let pg = counter(page).at(loc).first()
    let existing = groups.at(term, default: ())
    // Deduplicate identical page numbers for the same term
    let seen = false
    for item in existing {
      if item.pg == pg { seen = true }
    }
    if not seen {
      existing.push((pg: pg, loc: loc))
      groups.insert(term, existing)
    }
  }
  let sorted_terms = groups.keys().sorted(key: t => lower(t))

  // Group by first uppercase letter
  let by_letter = (:)
  for t in sorted_terms {
    let first = upper(t.slice(0, 1))
    let arr = by_letter.at(first, default: ())
    arr.push(t)
    by_letter.insert(first, arr)
  }
  let letters = by_letter.keys().sorted()

  columns(2, gutter: 12pt)[
    #set text(size: 8.2pt, fill: charcoal)
    #set par(leading: 0.45em, spacing: 0.35em)
    #for letter in letters {
      let terms = by_letter.at(letter)
      let first_term = terms.first()
      let first_refs = groups.at(first_term).sorted(key: r => r.pg)
      let first_links = first_refs.map(r => link(r.loc)[#text(weight: "bold", fill: ink)[#r.pg]])
      // Keep letter header attached to its first entry so no letter header is ever orphaned
      block(breakable: false, above: 6pt, below: 2.5pt)[
        #text(size: 10pt, weight: "bold", fill: ink)[#letter]
        #v(-4pt)
        #line(length: 100%, stroke: 0.8pt + ink)
        #v(2pt)
        #first_term #h(3pt) #box(width: 1fr, repeat[#text(fill: rgb("#999999"))[.]]) #h(3pt) #first_links.join(", ")
      ]
      for t in terms.slice(1) {
        let refs = groups.at(t).sorted(key: r => r.pg)
        let links = refs.map(r => link(r.loc)[#text(weight: "bold", fill: ink)[#r.pg]])
        block(above: 0pt, below: 2.5pt)[
          #t #h(3pt) #box(width: 1fr, repeat[#text(fill: rgb("#999999"))[.]]) #h(3pt) #links.join(", ")
        ]
      }
    }
  ]
}

// Document setup wrapper
#let guide_doc(title: "Monopainter User's Guide", version: "0.8", body) = {
  set document(
    title: title,
    author: "Monopainter",
    keywords: ("Monopainter", "Supernote", "Manta", "Nomad", "E-Ink", "Painting", "User Guide"),
  )

  set page(
    width: 135mm,
    height: 180mm,
    margin: (top: 15mm, bottom: 14mm, left: 11.5mm, right: 11.5mm),
    fill: white,
    header: context {
      let pg = counter(page).get().first()
      if pg > 1 {
        let headings = query(selector(heading.where(level: 1)).before(here()))
        let section = if headings.len() > 0 { headings.last().body } else [Monopainter]
        set text(size: 7.5pt, fill: muted)
        grid(
          columns: (1fr, auto),
          align(left)[#text(weight: "bold", fill: charcoal)[#section]],
          align(right)[MONOPAINTER USER'S GUIDE],
        )
        v(-5pt)
        line(length: 100%, stroke: 0.5pt + rule_gray)
      }
    },
    footer: context {
      let pg = counter(page).get().first()
      if pg > 1 {
        set text(size: 7.5pt, fill: muted)
        line(length: 100%, stroke: 0.5pt + rule_gray)
        v(-4pt)
        grid(
          columns: (1fr, auto, 1fr),
          align(left)[v#version · Manta & Nomad],
          align(center)[
            #link(<toc-page>)[#underline[Contents]]
            #h(6pt)·#h(6pt)
            #link(<index-page>)[#underline[Index]]
          ],
          align(right)[#text(weight: "bold", fill: ink)[#pg]],
        )
      }
    },
  )

  set text(
    font: ("Segoe UI", "DejaVu Sans", "Arial"),
    size: 9.6pt,
    fill: charcoal,
    lang: "en",
  )

  set par(
    leading: 0.62em,
    spacing: 0.72em,
    justify: false,
  )

  // Heading styles (Level 1 is rendered cleanly inside part_opener or standalone)
  show heading.where(level: 2): it => block(
    above: 11pt,
    below: 5pt,
    sticky: true,
  )[
    #text(size: 12pt, weight: "bold", fill: ink)[#it.body]
    #v(-4pt)
    #line(length: 100%, stroke: 0.9pt + ink)
  ]

  show heading.where(level: 3): it => block(
    above: 8.5pt,
    below: 3.5pt,
    sticky: true,
  )[
    #text(size: 10.2pt, weight: "bold", fill: ink)[#it.body]
  ]

  set list(indent: 8pt, body-indent: 5pt, marker: text(weight: "bold", fill: ink)[▪])
  set enum(indent: 8pt, body-indent: 5pt)

  // Crisp TOC outline styling
  show outline.entry.where(level: 1): it => {
    v(5pt, weak: true)
    text(weight: "bold", size: 9.8pt, fill: ink)[#it]
  }
  show outline.entry.where(level: 2): it => {
    text(size: 8.9pt, fill: charcoal)[#it]
  }

  body
}
