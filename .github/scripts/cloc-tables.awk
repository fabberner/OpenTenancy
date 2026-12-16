# Turns cloc's CSV output into compact Markdown tables for the pull request comment (workflow "Lines of code").
#   awk -v mode=project -f cloc-tables.awk diff.csv totals.csv   whole project per language, with the net change
#   awk -v mode=diff    -f cloc-tables.awk diff.csv              details of the change per language
# diff.csv comes from cloc --csv --diff, totals.csv from cloc --csv. Columns are found by their header names, so the
# column order of cloc does not matter; the diff output separates fields with ", " and has no SUM row, so its sum is
# computed here. The SUM row comes last and in bold; in the diff, languages without changes are left out.
BEGIN { FS = "[ \t]*,[ \t]*" }

function value(name) { return (name in col) ? $(col[name]) + 0 : 0 }

# A number with thousands separators, e.g. 65,542.
function fmt(n,    s, out) {
  s = (n < 0 ? -n : n) ""
  out = ""
  while (length(s) > 3) {
    out = "," substr(s, length(s) - 2) out
    s = substr(s, 1, length(s) - 3)
  }
  return (n < 0 ? "-" : "") s out
}

function signed(n) { return n > 0 ? "+" fmt(n) : fmt(n) }

# A table row of the n cells in c[1..n], all in bold for the sum.
function row(c, n, bold,    i, line, cell) {
  line = "|"
  for (i = 1; i <= n; i++) {
    cell = (bold && c[i] != "") ? "**" c[i] "**" : c[i]
    line = line " " cell " |"
  }
  return line
}

# The net change of code lines per language as a table cell; empty without a change.
function change(language) { return (language in net && net[language] != 0) ? signed(net[language]) : "" }

FNR == 1 { file++; header = 0 }

# The header line names the columns; cloc puts its version into an extra column.
!header && (tolower($0) ~ /(^|,)"?language"?,/) {
  delete col
  for (i = 1; i <= NF; i++) {
    name = tolower($i)
    gsub(/"/, "", name)
    col[name] = i
  }
  header = 1
  if (mode == "diff") {
    print "| Language | Files new / changed / removed | Code added | Code changed | Code removed | Net |"
    print "|:--|:-:|--:|--:|--:|--:|"
  } else if (file == 2) {
    print "| Language | Files | Code | Comments | Blank lines | Change |"
    print "|:--|--:|--:|--:|--:|--:|"
  }
  next
}

!header || NF < 3 { next }

{
  language = $(col["language"])
  gsub(/"/, "", language)
}

# First (or only) file: the diff.
file == 1 {
  if (language == "SUM") next
  added = value("+ code"); changed = value("!= code"); removed = value("- code")
  newFiles = value("+ files"); changedFiles = value("!= files"); removedFiles = value("- files")
  if (added == 0 && changed == 0 && removed == 0 && newFiles == 0 && removedFiles == 0) next
  net[language] = added - removed
  total["added"] += added; total["changed"] += changed; total["removed"] += removed
  total["new"] += newFiles; total["changedFiles"] += changedFiles; total["removedFiles"] += removedFiles
  languages++
  if (mode == "diff") {
    delete c
    c[1] = language
    c[2] = newFiles " / " changedFiles " / " removedFiles
    c[3] = fmt(added); c[4] = fmt(changed); c[5] = fmt(removed); c[6] = signed(added - removed)
    print row(c, 6, 0)
  }
  next
}

# Second file in project mode: the totals of the head commit.
{
  delete c
  c[1] = language; c[2] = fmt(value("files")); c[3] = fmt(value("code"))
  c[4] = fmt(value("comment")); c[5] = fmt(value("blank"))
  if (language == "SUM") {
    c[6] = languages > 0 ? signed(total["added"] - total["removed"]) : ""
    sum = row(c, 6, 1)
  } else {
    c[6] = change(language)
    seen[language] = 1
    print row(c, 6, 0)
  }
}

END {
  if (mode == "diff") {
    if (languages > 0) {
      delete c
      c[1] = "SUM"
      c[2] = total["new"] " / " total["changedFiles"] " / " total["removedFiles"]
      c[3] = fmt(total["added"]); c[4] = fmt(total["changed"]); c[5] = fmt(total["removed"])
      c[6] = signed(total["added"] - total["removed"])
      print row(c, 6, 1)
    }
    exit
  }
  # Languages the pull request removes completely no longer appear in the totals.
  for (language in net) {
    if (!(language in seen) && net[language] != 0) {
      delete c
      c[1] = language; c[2] = 0; c[3] = 0; c[4] = 0; c[5] = 0; c[6] = change(language)
      print row(c, 6, 0)
    }
  }
  if (sum != "") {
    print sum
  }
}
