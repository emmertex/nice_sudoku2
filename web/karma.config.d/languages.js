// Serve the real language files. Without them every rendered string logs a failed load, and past about 1 MB of
// output the Kotlin Gradle plugin silently drops all test results while still reporting success.
const languages = require('path').resolve(__dirname, '../../../../web/src/jsMain/resources/languages');
config.files.push({ pattern: languages + '/*.json', included: false, served: true, watched: false });
config.proxies = Object.assign({}, config.proxies, { '/languages/': '/absolute' + languages + '/' });
// The lessons, which the Learn tests load as the app does
const learn = require('path').resolve(__dirname, '../../../../web/src/jsMain/resources/learn');
config.files.push({ pattern: learn + '/*.json', included: false, served: true, watched: false });
config.proxies['/learn/'] = '/absolute' + learn + '/';
