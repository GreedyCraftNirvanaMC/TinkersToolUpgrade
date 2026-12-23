# Publishing TinkersToolUpgrade to CurseForge

## One-time setup

Create the CurseForge project first. In [the workflow](workflows/curseforge.yml), replace the empty string in `jobs.publish.env.CURSEFORGE_PROJECT_ID` with the quoted numeric project ID. Merge that change before creating the first tag. An empty ID blocks publishing. This value lives directly in the file.

In [Actions secrets](https://github.com/GreedyCraftNirvanaMC/TinkersToolUpgrade/settings/secrets/actions), add a repository secret named `CURSEFORGE_TOKEN` with a [CurseForge API token](https://authors.curseforge.com/#/settings/api-tokens) that can upload to this project. An organization secret with access to this repository also works. Keep the token out of Git, logs and ordinary Actions variables.

## Preview a build

In **Actions → CurseForge → Run workflow**, enter a tag such as `beta-1.0.3`. Download the `runtime-jar` artifact from the run and check the release type in the summary. Manual runs and pull requests that change the workflow only build and verify the JAR. They can run before credentials are configured.

## Publish

Choose a fresh version for this mod. The prefix sets the CurseForge **Release Type**. The workflow passes the numeric part to Gradle as `-Pmod_version=1.21.1-X.Y.Z` so the file name and NeoForge metadata agree. It leaves `gradle.properties` unchanged.

| New Git tag | CurseForge Release Type |
| --- | --- |
| `alpha-X.Y.Z` | Alpha |
| `beta-X.Y.Z` | Beta |
| `release-X.Y.Z` | Release |

For example, to publish **TinkersToolUpgrade-1.21.1-1.0.3.jar** as **Beta**, run these commands on the reviewed commit containing the workflow. The push triggers a real upload.

```sh
git tag beta-1.0.3
git push origin refs/tags/beta-1.0.3
```

Only a new matching tag in this repository can publish. A branch push, tag update or tag deletion cannot publish. Use a different numeric version for each file, even when changing the release type. Check CurseForge before retrying a failed upload.

The build uses Java 21 and the Gradle wrapper. It verifies the entry class, mod ID and version before handing one runtime JAR to [mc-publish](https://github.com/Kira-NT/mc-publish). The upload targets NeoForge 1.21.1 on client and server. It links to the tagged source and does not create a GitHub Release.

The workflow builds TinkersNirvana 1.0.8 and TinkersArmoryNirvana 1.0.14 from pinned commits. When changing these compile dependencies, update the checkout refs and matching JAR paths together. Only TinkersToolUpgrade is uploaded.
