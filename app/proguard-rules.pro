# R8 rules for the release build.
#
# Deliberately empty of `-keep` lines. Nothing in this app is reached by name at runtime:
#
# * the two datasets are parsed by hand in `data/DatasetParser.kt` (no reflection, no serialisation
#   library), and `data/FlightStore.kt` uses the platform's `org.json`, which lives in the framework
#   and is never shrunk;
# * screens are Compose functions, and Compose ships its own consumer rules;
# * `MainActivity` is named in the manifest, which R8 reads, so it is kept without a rule;
# * haze (`dev.chrisbanes.haze`) ships consumer rules with its AAR.
#
# If a keep rule appears here, it must say what resolves the name and why, or it is hiding a bug
# that shrinking merely exposed.
