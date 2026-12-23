# MobileBot11

Android-first personal agent with a hybrid architecture.

## Project goals

- Use the Android device's local CPU for on-device tasks and local inference where practical.
- Use GitHub as the project's source of truth for code, knowledge, version history, and generated deliverables.
- Support user-directed workflows such as creating APK projects, writing code, and generating documents.
- Retrieve completed artifacts from the user's repository onto the Android device.

## Architecture direction

- **Device:** Android app/agent and local execution layer.
- **Local brain:** device CPU, with optional local models when device resources allow.
- **Cloud/repository layer:** GitHub repositories, commits, releases, and Actions where appropriate.
- **Mode:** hybrid.
- **Autonomy:** autonomous within explicitly configured permissions and safety boundaries.

## Development principles

1. Keep secrets, access tokens, and private credentials out of Git.
2. Make changes in small, reviewable commits.
3. Test each component on Android before relying on it.
4. Request confirmation before destructive actions, publishing, or external side effects.
5. Document setup steps in Russian where practical.

## Initial status

Repository initialized. Detailed architecture, Android runtime, task planner, GitHub integration, and artifact delivery are planned development stages.
