# Turns Google Play's supported-devices list (already UTF-8, one CSV row per
# line: Retail Branding, Marketing Name, Device, Model) into "model<TAB>name"
# lines for the app's device-name table. Run with gawk and the FPAT below, as
# scripts/device_names.sh does: fields may be quoted and hold commas.
#
# The model is what a phone's browser sends (SM-A546E); the name is what it is
# sold under (Galaxy A54 5G). The brand goes in front when the name lacks it
# (SPARK 10 -> TECNO SPARK 10), except for brands whose series names are known
# on their own (Galaxy, Pixel, Redmi). The first name listed for a model wins.

function unquote(value) {
    if (value ~ /^".*"$/) value = substr(value, 2, length(value) - 2)
    gsub(/""/, "\"", value)
    return value
}

function clean(value) {
    gsub(/[\t\r\n]+/, " ", value)
    gsub(/ +/, " ", value)
    gsub(/^ | $/, "", value)
    return value
}

BEGIN {
    split("samsung google xiaomi redmi poco apple", known, " ")
    for (i in known) selfNamed[known[i]] = 1
}

NR == 1 { next }

{
    brand = clean(unquote($1))
    name = clean(unquote($2))
    model = clean(unquote($4))
    if (model == "" || name == "") next

    key = tolower(model)
    if (key in seen) next
    if (tolower(name) == key) next

    shown = name
    lowerBrand = tolower(brand)
    if (brand != "" && !(lowerBrand in selfNamed) && index(tolower(name), lowerBrand) == 0) {
        shown = brand " " name
    }

    seen[key] = 1
    print model "\t" shown
}
