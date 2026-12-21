# App-specific R8 rules for release builds.
#
# Room generates its DAO implementations ahead of time and AndroidX libraries
# ship their own consumer rules; the app uses no reflection or runtime class
# lookups, so no extra keep rules are needed today. Add rules here only when a
# library or feature requires them.
