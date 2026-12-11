add_test([=[StatisticsScreenTest.RendersOnlineStatusAndExplicitHistoryLimitation]=]  [==[/Users/lauralupi/Documents/PISSIR project/Connected-Games/edge/build/dev/hub/tests/hub_statistics_tests]==] [==[--gtest_filter=StatisticsScreenTest.RendersOnlineStatusAndExplicitHistoryLimitation]==] --gtest_also_run_disabled_tests)
set_tests_properties([=[StatisticsScreenTest.RendersOnlineStatusAndExplicitHistoryLimitation]=]
  PROPERTIES
    
    _CMAKE_TEST_BUILD_DEPENDS [==[/Users/lauralupi/Documents/PISSIR project/Connected-Games/edge/build/dev/hub/tests/hub_statistics_tests]==]
    DEF_SOURCE_LINE [==[/Users/lauralupi/Documents/PISSIR project/Connected-Games/edge/hub/tests/adapters/in/console/statistics_screen_test.cpp:8]==]
    WORKING_DIRECTORY [==[/Users/lauralupi/Documents/PISSIR project/Connected-Games/edge/build/dev/hub/tests]==]
    SKIP_REGULAR_EXPRESSION [==[\[  SKIPPED \]]==]
    
)
add_test([=[StatisticsScreenTest.ShowsApiErrorWithoutDiscardingPreviouslyLoadedStats]=]  [==[/Users/lauralupi/Documents/PISSIR project/Connected-Games/edge/build/dev/hub/tests/hub_statistics_tests]==] [==[--gtest_filter=StatisticsScreenTest.ShowsApiErrorWithoutDiscardingPreviouslyLoadedStats]==] --gtest_also_run_disabled_tests)
set_tests_properties([=[StatisticsScreenTest.ShowsApiErrorWithoutDiscardingPreviouslyLoadedStats]=]
  PROPERTIES
    
    _CMAKE_TEST_BUILD_DEPENDS [==[/Users/lauralupi/Documents/PISSIR project/Connected-Games/edge/build/dev/hub/tests/hub_statistics_tests]==]
    DEF_SOURCE_LINE [==[/Users/lauralupi/Documents/PISSIR project/Connected-Games/edge/hub/tests/adapters/in/console/statistics_screen_test.cpp:26]==]
    WORKING_DIRECTORY [==[/Users/lauralupi/Documents/PISSIR project/Connected-Games/edge/build/dev/hub/tests]==]
    SKIP_REGULAR_EXPRESSION [==[\[  SKIPPED \]]==]
    
)
add_test([=[StatsApiRepositoryTest.MapsVenueTotalsAndGameTypeBreakdown]=]  [==[/Users/lauralupi/Documents/PISSIR project/Connected-Games/edge/build/dev/hub/tests/hub_statistics_tests]==] [==[--gtest_filter=StatsApiRepositoryTest.MapsVenueTotalsAndGameTypeBreakdown]==] --gtest_also_run_disabled_tests)
set_tests_properties([=[StatsApiRepositoryTest.MapsVenueTotalsAndGameTypeBreakdown]=]
  PROPERTIES
    
    _CMAKE_TEST_BUILD_DEPENDS [==[/Users/lauralupi/Documents/PISSIR project/Connected-Games/edge/build/dev/hub/tests/hub_statistics_tests]==]
    DEF_SOURCE_LINE [==[/Users/lauralupi/Documents/PISSIR project/Connected-Games/edge/hub/tests/adapters/out/http/StatsApiRepositoryTest.cpp:8]==]
    WORKING_DIRECTORY [==[/Users/lauralupi/Documents/PISSIR project/Connected-Games/edge/build/dev/hub/tests]==]
    SKIP_REGULAR_EXPRESSION [==[\[  SKIPPED \]]==]
    
)
add_test([=[LoadVenueStatsServiceTest.LoadsVenueSummaryThroughRepositoryPort]=]  [==[/Users/lauralupi/Documents/PISSIR project/Connected-Games/edge/build/dev/hub/tests/hub_statistics_tests]==] [==[--gtest_filter=LoadVenueStatsServiceTest.LoadsVenueSummaryThroughRepositoryPort]==] --gtest_also_run_disabled_tests)
set_tests_properties([=[LoadVenueStatsServiceTest.LoadsVenueSummaryThroughRepositoryPort]=]
  PROPERTIES
    
    _CMAKE_TEST_BUILD_DEPENDS [==[/Users/lauralupi/Documents/PISSIR project/Connected-Games/edge/build/dev/hub/tests/hub_statistics_tests]==]
    DEF_SOURCE_LINE [==[/Users/lauralupi/Documents/PISSIR project/Connected-Games/edge/hub/tests/application/LoadVenueStatsServiceTest.cpp:25]==]
    WORKING_DIRECTORY [==[/Users/lauralupi/Documents/PISSIR project/Connected-Games/edge/build/dev/hub/tests]==]
    SKIP_REGULAR_EXPRESSION [==[\[  SKIPPED \]]==]
    
)
set(hub_statistics_tests_TESTS [==[StatisticsScreenTest.RendersOnlineStatusAndExplicitHistoryLimitation]==] [==[StatisticsScreenTest.ShowsApiErrorWithoutDiscardingPreviouslyLoadedStats]==] [==[StatsApiRepositoryTest.MapsVenueTotalsAndGameTypeBreakdown]==] [==[LoadVenueStatsServiceTest.LoadsVenueSummaryThroughRepositoryPort]==])
