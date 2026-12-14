# Checklist for releasing WireMock

- [ ] Publish the release on GitHub (this triggers the release)
- [ ] Check the automated steps completed
- [ ] Update the README on Docker Hub
- [ ] Announce on the WireMock Community Slack
- [ ] Announce on social

## Publish the release
Release drafter should have created a draft release note called "next". Check it for sanity and edit it to add any additional information, then set the tag to the new version number and publish it.

Publishing the release creates the tag, which triggers the [Release](https://github.com/wiremock/wiremock/actions/workflows/release.yml) workflow. There is no need to bump the version in the repo beforehand - the version is taken from the tag at release time (between releases the version is `0.0.0-dev`).

## Check the automated steps completed
The Release workflow performs the following, so no manual action is needed:

1. Publishes the JARs to Maven Central. You can check progress [here](https://repo1.maven.org/maven2/org/wiremock/wiremock/)
2. Triggers the "Bump WireMock Versions" workflow on [wiremock.org](https://github.com/wiremock/wiremock.org), which updates the 4.x beta version shown on the site
3. Triggers the 4.x beta Docker release workflow (`release-4.x-beta.yml`) on [wiremock-docker](https://github.com/wiremock/wiremock-docker), with image version `1` and the newly released WireMock version bundled

Watch the [Release workflow run](https://github.com/wiremock/wiremock/actions/workflows/release.yml) and the downstream runs in wiremock.org and wiremock-docker, and intervene if anything fails.

## Update the README on Docker Hub
Update the README manually on Docker Hub (until we get around to automating it).

## Post an announcement on the WireMock Community Slack
Announce in the #announcments channel then link to the message from #general.

## Shout about it on as many social media platforms as possible
You know the drill.
